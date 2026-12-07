package com.smartbuy.recommendation.algorithm;

import com.smartbuy.dto.response.ProductResponse;
import com.smartbuy.entity.Product;
import com.smartbuy.recommendation.dto.RecommendationResponse;
import com.smartbuy.recommendation.scoring.RecommendationScoringConfig;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;

/**
 * Shared pure recommendation ranking core used identically by both online inference
 * and the offline chronological evaluation harness (eliminating train/serve skew).
 */
@Component
public class HybridRecommendationCore {

    public record CandidateScore(Product product, double score, String explanation) {}

    private final CosineSimilarity cosineSimilarity;
    private final RecommendationScoringConfig scoringConfig;

    public HybridRecommendationCore(
            CosineSimilarity cosineSimilarity,
            RecommendationScoringConfig scoringConfig) {
        this.cosineSimilarity = cosineSimilarity;
        this.scoringConfig = scoringConfig;
    }

    /**
     * Computes user-based cosine collaborative scores for candidate items using peer users'
     * weighted interaction maps.
     */
    public Map<Long, Double> computeUserBasedCollaborativeScores(
            Map<Long, Double> targetUserItemWeights,
            Map<Long, Map<Long, Double>> peerUserItemWeights) {
        if (targetUserItemWeights == null || targetUserItemWeights.isEmpty()
                || peerUserItemWeights == null || peerUserItemWeights.isEmpty()) {
            return Map.of();
        }

        Map<String, Double> targetCosineVec = toStringKeyVector(targetUserItemWeights);
        Map<Long, Double> weightedCandidateSum = new HashMap<>();
        double simNorm = 0.0;

        for (Map.Entry<Long, Map<Long, Double>> peerEntry : peerUserItemWeights.entrySet()) {
            Map<Long, Double> peerItems = peerEntry.getValue();
            if (peerItems == null || peerItems.isEmpty()) {
                continue;
            }
            double sim = cosineSimilarity.calculate(targetCosineVec, toStringKeyVector(peerItems));
            if (sim <= 0.0) {
                continue;
            }
            simNorm += sim;
            for (Map.Entry<Long, Double> itemEntry : peerItems.entrySet()) {
                Long itemId = itemEntry.getKey();
                if (!targetUserItemWeights.containsKey(itemId)) {
                    weightedCandidateSum.merge(itemId, sim * itemEntry.getValue(), Double::sum);
                }
            }
        }

        if (weightedCandidateSum.isEmpty() || simNorm <= 0.0) {
            return Map.of();
        }

        double maxRaw = weightedCandidateSum.values().stream().mapToDouble(Double::doubleValue).max().orElse(1.0);
        if (maxRaw <= 0.0) {
            return Map.of();
        }
        Map<Long, Double> normalized = new HashMap<>();
        weightedCandidateSum.forEach((k, v) -> normalized.put(k, Math.min(1.0, v / maxRaw)));
        return normalized;
    }

    /**
     * Ranks candidate products using normalized content similarity, blended CF, popularity,
     * recency decay, duplicate prevention, and category diversity re-ranking.
     */
    public List<RecommendationResponse> rankHybrid(
            Map<String, Double> userContentProfile,
            Map<Long, Double> collaborativeScores,
            Map<Long, Double> interactionPopularityByProduct,
            List<Product> candidates,
            Function<Product, Map<String, Double>> featureVectorFn,
            double wContent,
            double wCollab,
            double wPop,
            double wRecency,
            double diversityPenalty,
            int limit) {

        if (candidates == null || candidates.isEmpty() || limit <= 0) {
            return List.of();
        }

        double maxReviews = candidates.stream().mapToInt(Product::getReviewCount).max().orElse(1);
        if (maxReviews <= 0) {
            maxReviews = 1.0;
        }
        double maxInteractPop = (interactionPopularityByProduct == null || interactionPopularityByProduct.isEmpty())
                ? 1.0
                : interactionPopularityByProduct.values().stream().mapToDouble(Double::doubleValue).max().orElse(1.0);
        if (maxInteractPop <= 0) {
            maxInteractPop = 1.0;
        }

        LocalDateTime now = LocalDateTime.now();
        Set<Long> seenIds = new HashSet<>();
        List<CandidateScore> scored = new ArrayList<>();

        for (Product candidate : candidates) {
            if (candidate == null || candidate.getId() == null || !seenIds.add(candidate.getId())) {
                continue;
            }
            if (!candidate.isActive() || candidate.isArchived() || candidate.getAvailableStock() <= 0) {
                continue;
            }

            Map<String, Double> candVec = featureVectorFn.apply(candidate);
            double contentSim = (userContentProfile == null || userContentProfile.isEmpty())
                    ? 0.0
                    : cosineSimilarity.calculate(userContentProfile, candVec);
            double collabSim = collaborativeScores != null
                    ? collaborativeScores.getOrDefault(candidate.getId(), 0.0)
                    : 0.0;

            double reviewNorm = Math.log1p(candidate.getReviewCount()) / Math.log1p(maxReviews);
            double ratingNorm = Math.min(1.0, Math.max(0.0, candidate.getAverageRating() / 5.0));
            double interactNorm = interactionPopularityByProduct != null
                    ? Math.min(1.0, interactionPopularityByProduct.getOrDefault(candidate.getId(), 0.0) / maxInteractPop)
                    : 0.0;
            double popScore = (0.45 * reviewNorm) + (0.35 * ratingNorm) + (0.20 * interactNorm);

            long daysOld = candidate.getCreatedAt() != null
                    ? Math.max(0L, Duration.between(candidate.getCreatedAt(), now).toDays())
                    : 0L;
            double recencyScore = Math.exp(-0.01 * daysOld);

            double finalScore = scoringConfig.computeScoreWithWeights(
                    wContent, wCollab, wPop, wRecency,
                    contentSim, collabSim, popScore, recencyScore
            );

            String explanation = buildExplanation(candidate, contentSim, collabSim, popScore);
            scored.add(new CandidateScore(candidate, finalScore, explanation));
        }

        List<CandidateScore> ordered = applyCategoryDiversity(scored, diversityPenalty, limit);
        return ordered.stream()
                .map(cs -> RecommendationResponse.of(
                        ProductResponse.fromEntity(cs.product()),
                        cs.score(),
                        cs.explanation()
                ))
                .toList();
    }

    private List<CandidateScore> applyCategoryDiversity(
            List<CandidateScore> candidates,
            double diversityPenalty,
            int limit) {
        candidates.sort(Comparator.comparingDouble(CandidateScore::score).reversed());
        if (diversityPenalty <= 0.0 || candidates.size() <= 1) {
            return candidates.stream().limit(limit).toList();
        }

        List<CandidateScore> remaining = new ArrayList<>(candidates);
        List<CandidateScore> selected = new ArrayList<>();
        Map<String, Integer> categoryCounts = new HashMap<>();

        while (!remaining.isEmpty() && selected.size() < limit) {
            int bestIdx = 0;
            double bestAdjusted = Double.NEGATIVE_INFINITY;

            for (int i = 0; i < remaining.size(); i++) {
                CandidateScore c = remaining.get(i);
                String catName = c.product().getCategory() != null
                        ? c.product().getCategory().getName().toLowerCase(Locale.ROOT)
                        : "__none__";
                int priorCount = categoryCounts.getOrDefault(catName, 0);
                double penalty = priorCount * diversityPenalty * 0.25;
                double adjusted = c.score() - penalty;
                if (adjusted > bestAdjusted) {
                    bestAdjusted = adjusted;
                    bestIdx = i;
                }
            }

            CandidateScore chosen = remaining.remove(bestIdx);
            selected.add(chosen);
            String catName = chosen.product().getCategory() != null
                    ? chosen.product().getCategory().getName().toLowerCase(Locale.ROOT)
                    : "__none__";
            categoryCounts.merge(catName, 1, Integer::sum);
        }
        return selected;
    }

    private String buildExplanation(Product candidate, double contentSim, double collabSim, double popScore) {
        if (collabSim > contentSim && collabSim > 0.25) {
            return "Customers with similar interests also interacted with this";
        }
        if (contentSim > 0.35) {
            return "Similar to products you browsed or saved";
        }
        if (popScore > 0.50) {
            return "Popular in " + (candidate.getCategory() != null ? candidate.getCategory().getName() : "SmartBuy");
        }
        return "Recommended based on your shopping profile";
    }

    private Map<String, Double> toStringKeyVector(Map<Long, Double> numericMap) {
        Map<String, Double> vec = new HashMap<>();
        numericMap.forEach((k, v) -> vec.put("p:" + k, v));
        return vec;
    }
}
