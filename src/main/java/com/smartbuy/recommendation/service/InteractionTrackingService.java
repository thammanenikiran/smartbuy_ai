package com.smartbuy.recommendation.service;

import com.smartbuy.entity.Product;
import com.smartbuy.entity.RecommendationFeedback;
import com.smartbuy.entity.SearchHistory;
import com.smartbuy.entity.User;
import com.smartbuy.entity.UserInteraction;
import com.smartbuy.recommendation.scoring.RecommendationScoringConfig;
import com.smartbuy.repository.ProductRepository;
import com.smartbuy.repository.RecommendationFeedbackRepository;
import com.smartbuy.repository.SearchHistoryRepository;
import com.smartbuy.repository.UserInteractionRepository;
import com.smartbuy.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

/**
 * Centralizes customer behavior tracking with configurable interaction weights,
 * rapid-repeat event deduplication, search history persistence, and recommendation attribution.
 */
@Service
public class InteractionTrackingService {

    private static final List<String> ATTRIBUTION_ACTIONS = List.of("IMPRESSION", "CLICK", "CART");

    private final UserInteractionRepository interactionRepository;
    private final RecommendationFeedbackRepository feedbackRepository;
    private final SearchHistoryRepository searchHistoryRepository;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final RecommendationScoringConfig scoringConfig;

    public InteractionTrackingService(
            UserInteractionRepository interactionRepository,
            RecommendationFeedbackRepository feedbackRepository,
            SearchHistoryRepository searchHistoryRepository,
            UserRepository userRepository,
            ProductRepository productRepository,
            RecommendationScoringConfig scoringConfig) {
        this.interactionRepository = interactionRepository;
        this.feedbackRepository = feedbackRepository;
        this.searchHistoryRepository = searchHistoryRepository;
        this.userRepository = userRepository;
        this.productRepository = productRepository;
        this.scoringConfig = scoringConfig;
    }

    @Transactional
    public void recordDedupedInteraction(
            User user,
            Product product,
            UserInteraction.InteractionType type,
            String context) {
        if (user == null || product == null || type == null) {
            return;
        }
        boolean shouldDedup = type == UserInteraction.InteractionType.VIEW
                || type == UserInteraction.InteractionType.SEARCH
                || type == UserInteraction.InteractionType.REC_IMPRESSION;

        if (shouldDedup && scoringConfig.getInteractionDedupWindowSeconds() > 0) {
            Instant cutoff = Instant.now().minusSeconds(scoringConfig.getInteractionDedupWindowSeconds());
            if (interactionRepository.existsByUserAndProductAndInteractionTypeAndTimestampAfter(user, product, type, cutoff)) {
                return;
            }
        }

        UserInteraction ui = new UserInteraction(user, product, type, context);
        ui.setWeight(scoringConfig.weightFor(type));
        interactionRepository.save(ui);
    }

    @Transactional
    public void recordSearchAndTopMatch(String userEmail, String query, List<Long> matchedProductIds) {
        if (userEmail == null || userEmail.isBlank() || query == null || query.isBlank()) {
            return;
        }
        userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT)).ifPresent(user -> {
            searchHistoryRepository.save(new SearchHistory(user, query.trim()));
            if (matchedProductIds != null && !matchedProductIds.isEmpty()) {
                productRepository.findByIdAndArchivedFalse(matchedProductIds.get(0))
                        .ifPresent(topProduct -> recordDedupedInteraction(
                                user,
                                topProduct,
                                UserInteraction.InteractionType.SEARCH,
                                "catalog_search"
                        ));
            }
        });
    }

    @Transactional
    public void recordWishlistAdd(User user, Product product) {
        recordDedupedInteraction(user, product, UserInteraction.InteractionType.WISHLIST, "wishlist_add");
    }

    @Transactional
    public void recordCartAdd(User user, Product product) {
        recordDedupedInteraction(user, product, UserInteraction.InteractionType.CART, "cart_add");
        attributeConversionIfRecentRecommendation(user, product, "CART");
    }

    @Transactional
    public void recordPurchaseAttribution(User user, Product product) {
        attributeConversionIfRecentRecommendation(user, product, "PURCHASE");
    }

    private void attributeConversionIfRecentRecommendation(User user, Product product, String conversionAction) {
        if (user == null || product == null) {
            return;
        }
        Instant windowStart = Instant.now().minus(7, ChronoUnit.DAYS);
        feedbackRepository
                .findTopByUserAndProductAndActionInAndTimestampAfterOrderByTimestampDesc(
                        user,
                        product,
                        ATTRIBUTION_ACTIONS,
                        windowStart
                )
                .ifPresent(prior -> feedbackRepository.save(
                        new RecommendationFeedback(
                                user,
                                product,
                                prior.getRecommendationType(),
                                conversionAction
                        )
                ));
    }
}
