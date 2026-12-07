package com.smartbuy.recommendation.service.impl;

import com.smartbuy.dto.response.ProductResponse;
import com.smartbuy.entity.*;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.recommendation.algorithm.ContentBasedRecommender;
import com.smartbuy.recommendation.algorithm.CosineSimilarity;
import com.smartbuy.recommendation.dto.InteractionEventRequest;
import com.smartbuy.recommendation.dto.RecommendationFeedbackRequest;
import com.smartbuy.recommendation.dto.RecommendationMetricsResponse;
import com.smartbuy.recommendation.dto.RecommendationResponse;
import com.smartbuy.recommendation.scoring.RecommendationScoringConfig;
import com.smartbuy.recommendation.service.RecommendationService;
import com.smartbuy.repository.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class RecommendationServiceImpl implements RecommendationService {

    private static final int MAX_FEATURE_CACHE_SIZE = 5_000;

    private record CachedFeatureVector(LocalDateTime updatedAt, Map<String, Double> vector) {}

    private final UserInteractionRepository interactionRepository;
    private final RecommendationFeedbackRepository feedbackRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CustomerPreferenceRepository preferenceRepository;
    private final ContentBasedRecommender contentRecommender;
    private final CosineSimilarity cosineSimilarity;
    private final RecommendationScoringConfig scoringConfig;
    private final ConcurrentHashMap<Long, CachedFeatureVector> featureVectorCache = new ConcurrentHashMap<>();

    @Autowired(required = false)
    private MeterRegistry meterRegistry;

    public RecommendationServiceImpl(
            UserInteractionRepository interactionRepository,
            RecommendationFeedbackRepository feedbackRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            CustomerPreferenceRepository preferenceRepository,
            ContentBasedRecommender contentRecommender,
            CosineSimilarity cosineSimilarity,
            RecommendationScoringConfig scoringConfig) {
        this.interactionRepository = interactionRepository;
        this.feedbackRepository = feedbackRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.preferenceRepository = preferenceRepository;
        this.contentRecommender = contentRecommender;
        this.cosineSimilarity = cosineSimilarity;
        this.scoringConfig = scoringConfig;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecommendationResponse> getPersonalizedRecommendations(String userEmail, int limit) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        List<Object[]> userWeights = interactionRepository.findUserProductWeights(user);

        // Cold Start handling: customer with no interactions
        if (userWeights.isEmpty()) {
            return handleColdStartCustomer(user, limit);
        }

        // Build User Profile Vector from interacted products in one batch query
        Map<String, Double> userProfileVector = new HashMap<>();
        Set<Long> interactedProductIds = new HashSet<>();
        Map<Long, Double> weightByProductId = new HashMap<>();

        for (Object[] row : userWeights) {
            Long pId = (Long) row[0];
            Double weight = ((Number) row[1]).doubleValue();
            interactedProductIds.add(pId);
            weightByProductId.merge(pId, weight, Double::sum);
        }

        List<Product> interactedProducts = interactedProductIds.isEmpty()
                ? List.of()
                : productRepository.findAllWithDetailsByIdIn(interactedProductIds);

        for (Product p : interactedProducts) {
            double weight = weightByProductId.getOrDefault(p.getId(), 0.0);
            Map<String, Double> pVec = getCachedFeatureVector(p);
            for (Map.Entry<String, Double> e : pVec.entrySet()) {
                userProfileVector.merge(e.getKey(), e.getValue() * weight, Double::sum);
            }
        }

        // Collaborative Candidates from co-interactions
        Map<Long, Double> collabScores = new HashMap<>();
        if (!interactedProductIds.isEmpty()) {
            List<Object[]> coInteractions = interactionRepository.findCollaborativeCandidatesForProducts(
                    new ArrayList<>(interactedProductIds),
                    PageRequest.of(0, 50)
            );
            double maxCollab = 1.0;
            for (Object[] row : coInteractions) {
                Long pId = (Long) row[0];
                double score = ((Number) row[1]).doubleValue();
                collabScores.put(pId, score);
                if (score > maxCollab) {
                    maxCollab = score;
                }
            }
            // Normalize collaborative scores to [0, 1]
            final double finalMaxCollab = maxCollab;
            collabScores.replaceAll((k, v) -> v / finalMaxCollab);
        }

        // Candidate products: all active, non-archived, in-stock products not yet interacted with
        List<Product> candidates = productRepository.findAvailableCatalogProducts().stream()
                .filter(p -> p.isActive() && !p.isArchived() && p.getAvailableStock() > 0 && !interactedProductIds.contains(p.getId()))
                .toList();

        if (candidates.isEmpty()) {
            return List.of();
        }

        // Popularity score normalization
        double maxReviews = candidates.stream().mapToInt(Product::getReviewCount).max().orElse(1);
        if (maxReviews == 0) maxReviews = 1.0;

        List<RecommendationResponse> scoredRecommendations = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        for (Product candidate : candidates) {
            Map<String, Double> candidateVec = getCachedFeatureVector(candidate);
            double contentSim = cosineSimilarity.calculate(userProfileVector, candidateVec);
            double collabSim = collabScores.getOrDefault(candidate.getId(), 0.0);
            double popScore = candidate.getReviewCount() / maxReviews;

            // Recency decay: products created recently score higher
            long daysOld = candidate.getCreatedAt() != null
                    ? Duration.between(candidate.getCreatedAt(), now).toDays()
                    : 0L;
            double recencyScore = Math.exp(-0.01 * Math.max(0, daysOld));

            double finalScore = scoringConfig.computeScore(contentSim, collabSim, popScore, recencyScore);

            String explanation;
            if (collabSim > contentSim && collabSim > 0.3) {
                explanation = "Customers with similar interests also loved this";
            } else if (contentSim > 0.4) {
                explanation = "Similar to products you viewed";
            } else if (popScore > 0.5) {
                explanation = "Popular in category " + (candidate.getCategory() != null ? candidate.getCategory().getName() : "");
            } else {
                explanation = "Recommended based on your shopping behavior";
            }

            ProductResponse pr = ProductResponse.fromEntity(candidate);
            scoredRecommendations.add(RecommendationResponse.of(pr, finalScore, explanation));
        }

        recordServedMetric("personalized");
        return scoredRecommendations.stream()
                .sorted(Comparator.comparingDouble(RecommendationResponse::score).reversed())
                .limit(Math.min(limit, 50))
                .toList();
    }

    private List<RecommendationResponse> handleColdStartCustomer(User user, int limit) {
        Optional<CustomerPreference> preference = preferenceRepository.findByUser(user);

        // 1. Try customer preference categories if defined (single catalog fetch)
        List<Product> availableCatalog = null;
        if (preference.isPresent() && preference.get().getPreferredCategories() != null) {
            String[] preferredCategories = preference.get().getPreferredCategories().split("[,;]");
            for (String catName : preferredCategories) {
                String trimmed = catName.trim();
                if (!trimmed.isBlank()) {
                    if (availableCatalog == null) {
                        availableCatalog = productRepository.findAvailableCatalogProducts();
                    }
                    List<Product> categoryProducts = availableCatalog.stream()
                            .filter(p -> p.isActive() && !p.isArchived() && p.getAvailableStock() > 0
                                    && p.getCategory() != null
                                    && p.getCategory().getName().equalsIgnoreCase(trimmed))
                            .limit(limit)
                            .toList();

                    if (!categoryProducts.isEmpty()) {
                        recordServedMetric("cold_start");
                        return categoryProducts.stream()
                                .map(p -> RecommendationResponse.of(
                                        ProductResponse.fromEntity(p),
                                        0.85,
                                        "Popular in your preferred category: " + trimmed
                                ))
                                .toList();
                    }
                }
            }
        }

        // 2. Fall back to trending / popular products
        return getTrendingRecommendations(limit);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "similarProducts", key = "#productId + '_' + #limit")
    public List<RecommendationResponse> getSimilarProducts(Long productId, int limit) {
        Product target = productRepository.findByIdAndArchivedFalse(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + productId));

        Map<String, Double> targetVec = getCachedFeatureVector(target);

        List<Product> candidates = productRepository.findAvailableCatalogProducts().stream()
                .filter(p -> p.isActive() && !p.isArchived() && p.getAvailableStock() > 0 && !Objects.equals(p.getId(), productId))
                .toList();

        List<RecommendationResponse> results = new ArrayList<>();
        for (Product candidate : candidates) {
            double similarity = cosineSimilarity.calculate(targetVec, getCachedFeatureVector(candidate));
            if (similarity > 0.1) {
                String explanation = (target.getCategory() != null && candidate.getCategory() != null
                        && Objects.equals(target.getCategory().getId(), candidate.getCategory().getId()))
                        ? "Similar features in " + target.getCategory().getName()
                        : "Similar product characteristics";

                results.add(RecommendationResponse.of(ProductResponse.fromEntity(candidate), similarity, explanation));
            }
        }

        recordServedMetric("similar");
        return results.stream()
                .sorted(Comparator.comparingDouble(RecommendationResponse::score).reversed())
                .limit(Math.min(limit, 20))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "trendingProducts", key = "'rec_' + #limit")
    public List<RecommendationResponse> getTrendingRecommendations(int limit) {
        List<Product> trending = productRepository.findTrendingProducts(PageRequest.of(0, Math.min(limit, 50)));
        recordServedMetric("trending");

        return trending.stream()
                .map(p -> RecommendationResponse.of(
                        ProductResponse.fromEntity(p),
                        0.90,
                        "Trending popularity across SmartBuy AI"
                ))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecommendationResponse> getFrequentlyBoughtTogether(Long productId, int limit) {
        productRepository.findByIdAndArchivedFalse(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + productId));

        List<Object[]> coInteractions = interactionRepository.findCoInteractedProducts(
                productId,
                PageRequest.of(0, Math.min(limit, 10))
        );

        if (coInteractions.isEmpty()) {
            // Fall back to category related products
            return getSimilarProducts(productId, limit);
        }

        List<Long> coIds = coInteractions.stream()
                .map(row -> (Long) row[0])
                .toList();
        Map<Long, Product> productById = productRepository.findAllWithDetailsByIdIn(coIds).stream()
                .collect(Collectors.toMap(Product::getId, p -> p));

        List<RecommendationResponse> results = new ArrayList<>();
        for (Long pId : coIds) {
            Product p = productById.get(pId);
            if (p != null && !p.isArchived() && p.isActive() && p.getAvailableStock() > 0) {
                results.add(RecommendationResponse.of(
                        ProductResponse.fromEntity(p),
                        0.95,
                        "Frequently purchased together with this product"
                ));
            }
        }
        recordServedMetric("fbt");
        return results;
    }

    private Map<String, Double> getCachedFeatureVector(Product product) {
        Long id = product.getId();
        if (id == null) {
            return contentRecommender.extractFeatureVector(product);
        }
        LocalDateTime updatedAt = product.getUpdatedAt();
        CachedFeatureVector cached = featureVectorCache.get(id);
        if (cached != null && Objects.equals(cached.updatedAt(), updatedAt)) {
            return cached.vector();
        }
        if (featureVectorCache.size() >= MAX_FEATURE_CACHE_SIZE) {
            featureVectorCache.clear();
        }
        Map<String, Double> extracted = Collections.unmodifiableMap(contentRecommender.extractFeatureVector(product));
        featureVectorCache.put(id, new CachedFeatureVector(updatedAt, extracted));
        return extracted;
    }

    private void recordServedMetric(String type) {
        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.recommendations.served", "type", type).increment();
        }
    }

    @Override
    @Transactional
    public void recordInteraction(String userEmail, InteractionEventRequest request) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        Product product = productRepository.findByIdAndArchivedFalse(request.getProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + request.getProductId()));

        UserInteraction interaction = new UserInteraction(
                user,
                product,
                request.getInteractionType(),
                request.getContext()
        );
        interactionRepository.save(interaction);
    }

    @Override
    @Transactional
    public void recordFeedback(String userEmail, RecommendationFeedbackRequest request) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        Product product = productRepository.findByIdAndArchivedFalse(request.getProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + request.getProductId()));

        RecommendationFeedback feedback = new RecommendationFeedback(
                user,
                product,
                request.getRecommendationType().toUpperCase(Locale.ROOT),
                request.getAction().toUpperCase(Locale.ROOT)
        );
        feedbackRepository.save(feedback);
    }

    @Override
    @Transactional(readOnly = true)
    public RecommendationMetricsResponse getEvaluationMetrics() {
        long impressions = feedbackRepository.countByAction("IMPRESSION");
        long clicks = feedbackRepository.countByAction("CLICK");
        long purchases = feedbackRepository.countByAction("PURCHASE");

        if (impressions == 0 && clicks == 0) {
            return new RecommendationMetricsResponse(
                    0, 0, 0.0, 0, 0.0, true,
                    "Insufficient recommendation feedback data in the database. Metrics will be calculated as users interact with recommendations."
            );
        }

        double ctr = impressions > 0 ? ((double) clicks / impressions) * 100.0 : 0.0;
        double convRate = clicks > 0 ? ((double) purchases / clicks) * 100.0 : 0.0;

        return new RecommendationMetricsResponse(
                impressions,
                clicks,
                Math.round(ctr * 100.0) / 100.0,
                purchases,
                Math.round(convRate * 100.0) / 100.0,
                false,
                "Metrics computed from real interaction events"
        );
    }
}
