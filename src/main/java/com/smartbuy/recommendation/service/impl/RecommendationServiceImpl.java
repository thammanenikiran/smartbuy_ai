package com.smartbuy.recommendation.service.impl;

import com.smartbuy.dto.response.ProductResponse;
import com.smartbuy.entity.*;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.recommendation.algorithm.ContentBasedRecommender;
import com.smartbuy.recommendation.algorithm.CosineSimilarity;
import com.smartbuy.recommendation.algorithm.HybridRecommendationCore;
import com.smartbuy.recommendation.dto.InteractionEventRequest;
import com.smartbuy.recommendation.dto.RecommendationFeedbackRequest;
import com.smartbuy.recommendation.dto.RecommendationMetricsResponse;
import com.smartbuy.recommendation.dto.RecommendationResponse;
import com.smartbuy.recommendation.scoring.RecommendationScoringConfig;
import com.smartbuy.recommendation.service.InteractionTrackingService;
import com.smartbuy.recommendation.service.RecommendationService;
import com.smartbuy.repository.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class RecommendationServiceImpl implements RecommendationService {

    private static final int MAX_FEATURE_CACHE_SIZE = 5_000;
    private static final Set<String> VALID_FEEDBACK_ACTIONS = Set.of("IMPRESSION", "CLICK", "DISMISS", "CART", "PURCHASE");

    private record CachedFeatureVector(LocalDateTime updatedAt, Map<String, Double> vector) {}

    private final UserInteractionRepository interactionRepository;
    private final RecommendationFeedbackRepository feedbackRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CustomerPreferenceRepository preferenceRepository;
    private final ContentBasedRecommender contentRecommender;
    private final CosineSimilarity cosineSimilarity;
    private final RecommendationScoringConfig scoringConfig;
    private final HybridRecommendationCore hybridCore;
    private final ConcurrentHashMap<Long, CachedFeatureVector> featureVectorCache = new ConcurrentHashMap<>();

    @Autowired(required = false)
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    private InteractionTrackingService interactionTrackingService;

    public RecommendationServiceImpl(
            UserInteractionRepository interactionRepository,
            RecommendationFeedbackRepository feedbackRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            CustomerPreferenceRepository preferenceRepository,
            ContentBasedRecommender contentRecommender,
            CosineSimilarity cosineSimilarity,
            RecommendationScoringConfig scoringConfig) {
        this(
                interactionRepository,
                feedbackRepository,
                productRepository,
                userRepository,
                preferenceRepository,
                contentRecommender,
                cosineSimilarity,
                scoringConfig,
                new HybridRecommendationCore(cosineSimilarity, scoringConfig)
        );
    }

    @Autowired
    public RecommendationServiceImpl(
            UserInteractionRepository interactionRepository,
            RecommendationFeedbackRepository feedbackRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            CustomerPreferenceRepository preferenceRepository,
            ContentBasedRecommender contentRecommender,
            CosineSimilarity cosineSimilarity,
            RecommendationScoringConfig scoringConfig,
            HybridRecommendationCore hybridCore) {
        this.interactionRepository = interactionRepository;
        this.feedbackRepository = feedbackRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.preferenceRepository = preferenceRepository;
        this.contentRecommender = contentRecommender;
        this.cosineSimilarity = cosineSimilarity;
        this.scoringConfig = scoringConfig;
        this.hybridCore = hybridCore != null
                ? hybridCore
                : new HybridRecommendationCore(cosineSimilarity, scoringConfig);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecommendationResponse> getPersonalizedRecommendations(String userEmail, int limit) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        int cappedLimit = Math.max(1, Math.min(limit, 50));
        Instant now = Instant.now();

        Map<Long, Double> userItemWeights = new HashMap<>();
        List<UserInteraction> detailedInteractions = interactionRepository.findDetailedByUser(user);
        if (detailedInteractions != null && !detailedInteractions.isEmpty()) {
            for (UserInteraction ui : detailedInteractions) {
                if (ui.getProduct() != null && ui.getProduct().getId() != null) {
                    double baseWeight = ui.getWeight() > 0 ? ui.getWeight() : scoringConfig.weightFor(ui.getInteractionType());
                    double decayed = scoringConfig.recencyAdjustedWeight(baseWeight, ui.getTimestamp(), now);
                    userItemWeights.merge(ui.getProduct().getId(), decayed, Double::sum);
                }
            }
        } else {
            List<Object[]> aggregatedWeights = interactionRepository.findUserProductWeights(user);
            if (aggregatedWeights != null) {
                for (Object[] row : aggregatedWeights) {
                    Long pId = (Long) row[0];
                    Double weight = ((Number) row[1]).doubleValue();
                    userItemWeights.merge(pId, weight, Double::sum);
                }
            }
        }

        if (userItemWeights.isEmpty()) {
            return handleColdStartCustomer(user, cappedLimit);
        }

        Set<Long> interactedProductIds = userItemWeights.keySet();
        List<Product> interactedProducts = productRepository.findAllWithDetailsByIdIn(interactedProductIds);

        Map<String, Double> userProfileVector = new HashMap<>();
        for (Product p : interactedProducts) {
            double weight = userItemWeights.getOrDefault(p.getId(), 0.0);
            Map<String, Double> pVec = getCachedFeatureVector(p);
            for (Map.Entry<String, Double> e : pVec.entrySet()) {
                userProfileVector.merge(e.getKey(), e.getValue() * weight, Double::sum);
            }
        }

        // 1. Item-based collaborative co-interaction signal
        Map<Long, Double> itemCfScores = new HashMap<>();
        List<Object[]> coInteractions = interactionRepository.findCollaborativeCandidatesForProducts(
                new ArrayList<>(interactedProductIds),
                PageRequest.of(0, 50)
        );
        if (coInteractions != null && !coInteractions.isEmpty()) {
            double maxItemCf = 0.0;
            for (Object[] row : coInteractions) {
                Long pId = (Long) row[0];
                double score = ((Number) row[1]).doubleValue();
                itemCfScores.put(pId, score);
                if (score > maxItemCf) {
                    maxItemCf = score;
                }
            }
            if (maxItemCf > 0.0) {
                final double norm = maxItemCf;
                itemCfScores.replaceAll((k, v) -> v / norm);
            }
        }

        // 2. User-based cosine collaborative filtering signal
        Map<Long, Double> userCfScores = computePeerCollaborativeScores(user.getId(), userItemWeights, now);

        // Blend User-Based CF and Item-Based CF
        Map<Long, Double> blendedCollab = new HashMap<>();
        Set<Long> collabKeys = new HashSet<>(itemCfScores.keySet());
        collabKeys.addAll(userCfScores.keySet());
        double uWeight = scoringConfig.getUserBasedCfWeight();
        double iWeight = scoringConfig.getItemBasedCfWeight();
        double totalCfW = Math.max(0.0001, uWeight + iWeight);
        for (Long pid : collabKeys) {
            double uScore = userCfScores.getOrDefault(pid, 0.0);
            double iScore = itemCfScores.getOrDefault(pid, 0.0);
            double blended = ((uWeight * uScore) + (iWeight * iScore)) / totalCfW;
            blendedCollab.put(pid, blended);
        }

        // 3. Global interaction popularity signal
        Map<Long, Double> interactionPopularity = fetchInteractionPopularityMap();

        // 4. Candidate catalog excluding archived, inactive, OOS, and already interacted items
        List<Product> candidates = productRepository.findAvailableCatalogProducts().stream()
                .filter(p -> p.isActive() && !p.isArchived()
                        && p.getAvailableStock() > 0
                        && !interactedProductIds.contains(p.getId()))
                .toList();

        if (candidates.isEmpty()) {
            recordServedMetric("personalized", "empty");
            return List.of();
        }

        List<RecommendationResponse> ranked = hybridCore.rankHybrid(
                userProfileVector,
                blendedCollab,
                interactionPopularity,
                candidates,
                this::getCachedFeatureVector,
                scoringConfig.getContentWeight(),
                scoringConfig.getCollaborativeWeight(),
                scoringConfig.getPopularityWeight(),
                scoringConfig.getRecencyWeight(),
                scoringConfig.getDiversityPenalty(),
                cappedLimit
        );

        recordServedMetric("personalized", "success");
        return ranked;
    }

    private Map<Long, Double> computePeerCollaborativeScores(
            Long targetUserId,
            Map<Long, Double> targetUserWeights,
            Instant now) {
        if (targetUserId == null || targetUserWeights.isEmpty()) {
            return Map.of();
        }
        List<UserInteraction> recent = interactionRepository.findAllRecentWithUserAndProduct(
                now.minus(180, ChronoUnit.DAYS)
        );
        if (recent == null || recent.isEmpty()) {
            return Map.of();
        }

        Map<Long, Map<Long, Double>> peerVectors = new HashMap<>();
        for (UserInteraction ui : recent) {
            if (ui.getUser() == null || ui.getUser().getId() == null || ui.getProduct() == null) {
                continue;
            }
            Long peerId = ui.getUser().getId();
            if (peerId.equals(targetUserId)) {
                continue;
            }
            double baseWeight = ui.getWeight() > 0 ? ui.getWeight() : scoringConfig.weightFor(ui.getInteractionType());
            double decayed = scoringConfig.recencyAdjustedWeight(baseWeight, ui.getTimestamp(), now);
            peerVectors.computeIfAbsent(peerId, id -> new HashMap<>())
                    .merge(ui.getProduct().getId(), decayed, Double::sum);
        }
        return hybridCore.computeUserBasedCollaborativeScores(targetUserWeights, peerVectors);
    }

    private Map<Long, Double> fetchInteractionPopularityMap() {
        List<Object[]> topPop = interactionRepository.findTopPopularProducts(PageRequest.of(0, 100));
        if (topPop == null || topPop.isEmpty()) {
            return Map.of();
        }
        Map<Long, Double> popMap = new HashMap<>();
        for (Object[] row : topPop) {
            if (row[0] != null && row[1] != null) {
                popMap.put((Long) row[0], ((Number) row[1]).doubleValue());
            }
        }
        return popMap;
    }

    private List<RecommendationResponse> handleColdStartCustomer(User user, int limit) {
        Optional<CustomerPreference> preferenceOpt = preferenceRepository.findByUser(user);
        if (preferenceOpt.isPresent()) {
            CustomerPreference pref = preferenceOpt.get();
            Set<String> preferredCats = parseCsvLower(pref.getPreferredCategories());
            Set<String> preferredBrands = parseCsvLower(pref.getPreferredBrands());

            if (!preferredCats.isEmpty() || !preferredBrands.isEmpty()) {
                List<Product> available = productRepository.findAvailableCatalogProducts();
                List<Product> matched = available.stream()
                        .filter(p -> p.isActive() && !p.isArchived() && p.getAvailableStock() > 0)
                        .filter(p -> {
                            boolean catMatch = !preferredCats.isEmpty() && p.getCategory() != null
                                    && preferredCats.contains(p.getCategory().getName().toLowerCase(Locale.ROOT));
                            boolean brandMatch = !preferredBrands.isEmpty() && p.getBrand() != null
                                    && preferredBrands.contains(p.getBrand().getName().toLowerCase(Locale.ROOT));
                            return catMatch || brandMatch;
                        })
                        .toList();

                if (!matched.isEmpty()) {
                    recordColdStartMetric("preferences");
                    recordServedMetric("cold_start", "cold_start");

                    double maxReviews = matched.stream().mapToInt(Product::getReviewCount).max().orElse(1);
                    if (maxReviews <= 0) maxReviews = 1.0;
                    final double maxRev = maxReviews;

                    return matched.stream()
                            .map(p -> {
                                boolean catMatch = p.getCategory() != null
                                        && preferredCats.contains(p.getCategory().getName().toLowerCase(Locale.ROOT));
                                boolean brandMatch = p.getBrand() != null
                                        && preferredBrands.contains(p.getBrand().getName().toLowerCase(Locale.ROOT));
                                double matchBoost = (catMatch ? 0.50 : 0.0) + (brandMatch ? 0.25 : 0.0);
                                double quality = 0.15 * (p.getAverageRating() / 5.0)
                                        + 0.10 * (Math.log1p(p.getReviewCount()) / Math.log1p(maxRev));
                                double score = Math.min(1.0, matchBoost + quality);
                                String targetLabel = catMatch ? p.getCategory().getName()
                                        : (p.getBrand() != null ? p.getBrand().getName() : "Preferences");
                                return RecommendationResponse.of(
                                        ProductResponse.fromEntity(p),
                                        score,
                                        "Matched to your preferred " + targetLabel
                                );
                            })
                            .sorted(Comparator.comparingDouble(RecommendationResponse::score).reversed())
                            .limit(limit)
                            .toList();
                }
            }
        }

        recordColdStartMetric("trending");
        return getTrendingRecommendations(limit);
    }

    private Set<String> parseCsvLower(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split("[,;]"))
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isBlank())
                .collect(Collectors.toSet());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "similarProducts", key = "#productId + '_' + #limit")
    public List<RecommendationResponse> getSimilarProducts(Long productId, int limit) {
        Product target = productRepository.findByIdAndArchivedFalse(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + productId));

        Map<String, Double> targetVec = getCachedFeatureVector(target);

        Set<Long> seenIds = new HashSet<>();
        List<Product> candidates = productRepository.findAvailableCatalogProducts().stream()
                .filter(p -> p.isActive() && !p.isArchived()
                        && p.getAvailableStock() > 0
                        && !Objects.equals(p.getId(), productId)
                        && seenIds.add(p.getId()))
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

        recordServedMetric("similar", "success");
        return results.stream()
                .sorted(Comparator.comparingDouble(RecommendationResponse::score).reversed())
                .limit(Math.max(1, Math.min(limit, 20)))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "trendingProducts", key = "'rec_' + #limit")
    public List<RecommendationResponse> getTrendingRecommendations(int limit) {
        int cappedLimit = Math.max(1, Math.min(limit, 50));
        List<Product> trending = productRepository.findTrendingProducts(PageRequest.of(0, cappedLimit));
        if (trending.isEmpty()) {
            recordServedMetric("trending", "empty");
            return List.of();
        }

        Map<Long, Double> interactionPop = fetchInteractionPopularityMap();
        double maxInteract = interactionPop.values().stream().mapToDouble(Double::doubleValue).max().orElse(1.0);
        if (maxInteract <= 0) maxInteract = 1.0;

        double maxReviews = trending.stream().mapToInt(Product::getReviewCount).max().orElse(1);
        if (maxReviews <= 0) maxReviews = 1.0;

        LocalDateTime now = LocalDateTime.now();
        Set<Long> seen = new HashSet<>();
        List<RecommendationResponse> results = new ArrayList<>();

        for (Product p : trending) {
            if (!p.isActive() || p.isArchived() || p.getAvailableStock() <= 0 || !seen.add(p.getId())) {
                continue;
            }
            double revNorm = Math.log1p(p.getReviewCount()) / Math.log1p(maxReviews);
            double ratNorm = Math.min(1.0, Math.max(0.0, p.getAverageRating() / 5.0));
            double intNorm = Math.min(1.0, interactionPop.getOrDefault(p.getId(), 0.0) / maxInteract);
            long daysOld = p.getCreatedAt() != null
                    ? Math.max(0L, Duration.between(p.getCreatedAt(), now).toDays())
                    : 0L;
            double recency = Math.exp(-0.01 * daysOld);
            double score = (0.40 * revNorm) + (0.25 * ratNorm) + (0.25 * intNorm) + (0.10 * recency);

            results.add(RecommendationResponse.of(
                    ProductResponse.fromEntity(p),
                    score,
                    "Trending popularity across SmartBuy AI"
            ));
        }

        results.sort(Comparator.comparingDouble(RecommendationResponse::score).reversed());
        recordServedMetric("trending", "success");
        return results;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecommendationResponse> getFrequentlyBoughtTogether(Long productId, int limit) {
        Product anchor = productRepository.findByIdAndArchivedFalse(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + productId));

        List<Object[]> coInteractions = interactionRepository.findCoInteractedProducts(
                productId,
                PageRequest.of(0, Math.max(1, Math.min(limit, 10)))
        );

        if (coInteractions.isEmpty()) {
            return getSimilarProducts(productId, limit);
        }

        List<Long> coIds = new ArrayList<>();
        Map<Long, Double> rawCoScores = new HashMap<>();
        double maxCo = 0.0;
        for (Object[] row : coInteractions) {
            Long coId = (Long) row[0];
            double val = ((Number) row[1]).doubleValue();
            coIds.add(coId);
            rawCoScores.put(coId, val);
            if (val > maxCo) {
                maxCo = val;
            }
        }
        final double normMaxCo = maxCo > 0.0 ? maxCo : 1.0;

        Map<Long, Product> productById = productRepository.findAllWithDetailsByIdIn(coIds).stream()
                .collect(Collectors.toMap(Product::getId, p -> p));
        Map<String, Double> anchorVec = getCachedFeatureVector(anchor);

        Set<Long> seen = new HashSet<>();
        List<RecommendationResponse> results = new ArrayList<>();
        for (Long pId : coIds) {
            if (!seen.add(pId)) {
                continue;
            }
            Product p = productById.get(pId);
            if (p != null && !p.isArchived() && p.isActive() && p.getAvailableStock() > 0) {
                double coNorm = rawCoScores.getOrDefault(pId, 0.0) / normMaxCo;
                double contentSim = cosineSimilarity.calculate(anchorVec, getCachedFeatureVector(p));
                double score = (0.75 * coNorm) + (0.25 * contentSim);
                results.add(RecommendationResponse.of(
                        ProductResponse.fromEntity(p),
                        score,
                        "Frequently purchased together with this product"
                ));
            }
        }
        results.sort(Comparator.comparingDouble(RecommendationResponse::score).reversed());
        recordServedMetric("fbt", "success");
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
            recordCacheMetric("feature_vector", "hit");
            return cached.vector();
        }
        recordCacheMetric("feature_vector", "miss");
        if (featureVectorCache.size() >= MAX_FEATURE_CACHE_SIZE) {
            featureVectorCache.clear();
        }
        Map<String, Double> extracted = Collections.unmodifiableMap(contentRecommender.extractFeatureVector(product));
        featureVectorCache.put(id, new CachedFeatureVector(updatedAt, extracted));
        return extracted;
    }

    private void recordServedMetric(String type, String outcome) {
        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.recommendations.served", "type", type).increment();
            meterRegistry.counter("smartbuy.recommendations.requests", "endpoint", type, "outcome", outcome).increment();
        }
    }

    private void recordColdStartMetric(String strategy) {
        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.recommendations.cold_start", "strategy", strategy).increment();
        }
    }

    private void recordCacheMetric(String cacheName, String result) {
        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.recommendations.cache", "cache", cacheName, "result", result).increment();
        }
    }

    @Override
    @Transactional
    public void recordInteraction(String userEmail, InteractionEventRequest request) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        Product product = productRepository.findByIdAndArchivedFalse(request.getProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + request.getProductId()));

        if (interactionTrackingService != null) {
            interactionTrackingService.recordDedupedInteraction(
                    user,
                    product,
                    request.getInteractionType(),
                    request.getContext()
            );
            return;
        }

        UserInteraction interaction = new UserInteraction(
                user,
                product,
                request.getInteractionType(),
                request.getContext()
        );
        interaction.setWeight(scoringConfig.weightFor(request.getInteractionType()));
        interactionRepository.save(interaction);
    }

    @Override
    @Transactional
    public void recordFeedback(String userEmail, RecommendationFeedbackRequest request) {
        User user = userRepository.findByEmail(userEmail.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        Product product = productRepository.findByIdAndArchivedFalse(request.getProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + request.getProductId()));

        String action = request.getAction().trim().toUpperCase(Locale.ROOT);
        if (!VALID_FEEDBACK_ACTIONS.contains(action)) {
            throw new IllegalArgumentException("Unsupported recommendation feedback action: " + action);
        }

        RecommendationFeedback feedback = new RecommendationFeedback(
                user,
                product,
                request.getRecommendationType().trim().toUpperCase(Locale.ROOT),
                action
        );
        feedbackRepository.save(feedback);
    }

    @Override
    @Transactional(readOnly = true)
    public RecommendationMetricsResponse getEvaluationMetrics() {
        long impressions = feedbackRepository.countByAction("IMPRESSION");
        long clicks = feedbackRepository.countByAction("CLICK");
        long cartAdds = feedbackRepository.countByAction("CART");
        long purchases = feedbackRepository.countByAction("PURCHASE");
        long engagedUsers = feedbackRepository.countDistinctUsersByActionIn(List.of("CLICK", "CART", "PURCHASE"));
        long totalCustomers = userRepository.count();
        long interactionsCount = interactionRepository.count();

        List<RecommendationMetricsResponse.ProductStatItem> mostRecommended = mapProductStats(
                feedbackRepository.findTopProductsByAction("IMPRESSION", PageRequest.of(0, 5))
        );
        List<RecommendationMetricsResponse.ProductStatItem> mostClicked = mapProductStats(
                feedbackRepository.findTopProductsByAction("CLICK", PageRequest.of(0, 5))
        );

        double ctr = impressions > 0 ? ((double) clicks / impressions) * 100.0 : 0.0;
        double convRate = clicks > 0 ? ((double) purchases / clicks) * 100.0 : 0.0;
        double engagementRate = totalCustomers > 0 ? ((double) engagedUsers / totalCustomers) * 100.0 : 0.0;

        boolean insufficient = (impressions == 0 && clicks == 0);
        String msg = insufficient
                ? "Insufficient recommendation feedback data in the database. Metrics will populate automatically as customers view and click recommendations."
                : "Online metrics computed from real MySQL recommendation feedback & interaction events (total interactions: " + interactionsCount + ").";

        return new RecommendationMetricsResponse(
                impressions,
                clicks,
                round2(ctr),
                cartAdds,
                purchases,
                round2(convRate),
                engagedUsers,
                round2(engagementRate),
                mostRecommended,
                mostClicked,
                insufficient,
                msg
        );
    }

    private List<RecommendationMetricsResponse.ProductStatItem> mapProductStats(List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream()
                .map(r -> new RecommendationMetricsResponse.ProductStatItem(
                        r[0] != null ? ((Number) r[0]).longValue() : null,
                        r[1] != null ? r[1].toString() : "",
                        r[2] != null ? r[2].toString() : "",
                        r[3] != null ? ((Number) r[3]).longValue() : 0L
                ))
                .toList();
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
