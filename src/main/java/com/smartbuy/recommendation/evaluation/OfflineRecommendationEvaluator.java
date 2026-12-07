package com.smartbuy.recommendation.evaluation;

import com.smartbuy.entity.Product;
import com.smartbuy.entity.UserInteraction;
import com.smartbuy.recommendation.algorithm.ContentBasedRecommender;
import com.smartbuy.recommendation.algorithm.CosineSimilarity;
import com.smartbuy.recommendation.algorithm.HybridRecommendationCore;
import com.smartbuy.recommendation.dto.RecommendationResponse;
import com.smartbuy.recommendation.scoring.RecommendationScoringConfig;
import com.smartbuy.repository.ProductRepository;
import com.smartbuy.repository.UserInteractionRepository;
import com.smartbuy.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Reproducible chronological offline evaluation harness comparing Popularity, Content-Based,
 * Collaborative Filtering, and Hybrid recommendation strategies without future-data leakage.
 */
@Service
public class OfflineRecommendationEvaluator {

    private static final int MIN_DISTINCT_ITEMS_PER_EVAL_USER = 4;
    private static final int DEFAULT_MIN_EVALUATED_USERS = 5;

    private record WeightCandidate(double wContent, double wCollab, double wPop, double wRecency) {}

    private static final List<WeightCandidate> VALIDATION_GRID = List.of(
            new WeightCandidate(0.40, 0.35, 0.15, 0.10),
            new WeightCandidate(0.50, 0.30, 0.10, 0.10),
            new WeightCandidate(0.35, 0.45, 0.10, 0.10),
            new WeightCandidate(0.45, 0.40, 0.10, 0.05),
            new WeightCandidate(0.30, 0.40, 0.20, 0.10)
    );

    private final UserInteractionRepository interactionRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final ContentBasedRecommender contentRecommender;
    private final CosineSimilarity cosineSimilarity;
    private final RecommendationScoringConfig scoringConfig;
    private final HybridRecommendationCore hybridCore;

    public OfflineRecommendationEvaluator(
            UserInteractionRepository interactionRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            ContentBasedRecommender contentRecommender,
            CosineSimilarity cosineSimilarity,
            RecommendationScoringConfig scoringConfig,
            HybridRecommendationCore hybridCore) {
        this.interactionRepository = interactionRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.contentRecommender = contentRecommender;
        this.cosineSimilarity = cosineSimilarity;
        this.scoringConfig = scoringConfig;
        this.hybridCore = hybridCore;
    }

    @Transactional(readOnly = true)
    public OfflineEvaluationReport evaluateLiveDatabase() {
        long totalUsers = userRepository.count();
        long totalInteractions = interactionRepository.count();
        List<Product> catalog = productRepository.findAvailableCatalogProducts();
        List<UserInteraction> allInteractions = interactionRepository.findAllDetailedOrderByTimestampAsc();

        return evaluateDataset(
                "REAL_DATABASE",
                totalUsers,
                totalInteractions,
                catalog,
                allInteractions,
                DEFAULT_MIN_EVALUATED_USERS
        );
    }

    /**
     * Evaluates a chronologically ordered dataset using strict per-user Train / Validation / Test splitting.
     * Returns {@code sufficientData = false} when fewer than {@code minEvaluatedUsers} qualify.
     */
    public OfflineEvaluationReport evaluateDataset(
            String dataSourceLabel,
            long totalUsersCount,
            long totalInteractionsCount,
            List<Product> catalog,
            List<UserInteraction> interactionsAscending,
            int minEvaluatedUsers) {

        List<Product> activeCatalog = catalog == null ? List.of() : catalog.stream()
                .filter(p -> p != null && p.getId() != null && p.isActive() && !p.isArchived() && p.getAvailableStock() > 0)
                .toList();

        if (activeCatalog.isEmpty() || interactionsAscending == null || interactionsAscending.isEmpty()) {
            return new OfflineEvaluationReport(
                    false,
                    dataSourceLabel,
                    totalUsersCount,
                    totalInteractionsCount,
                    0,
                    activeCatalog.size(),
                    null,
                    List.of(),
                    "Insufficient catalog or interaction records (" + totalUsersCount + " users, "
                            + totalInteractionsCount + " interactions) to run chronological train/validation/test evaluation."
            );
        }

        Map<Long, Product> productById = new HashMap<>();
        Map<Long, Map<String, Double>> featureVectors = new HashMap<>();
        for (Product p : activeCatalog) {
            productById.put(p.getId(), p);
            featureVectors.put(p.getId(), contentRecommender.extractFeatureVector(p));
        }

        // Deduplicate user interactions sequentially keeping chronological order per distinct item
        Map<Long, List<UserInteraction>> perUserOrdered = new LinkedHashMap<>();
        Map<Long, Set<Long>> seenItemsPerUser = new HashMap<>();
        for (UserInteraction ui : interactionsAscending) {
            if (ui.getUser() == null || ui.getUser().getId() == null
                    || ui.getProduct() == null || ui.getProduct().getId() == null) {
                continue;
            }
            Long uid = ui.getUser().getId();
            Long pid = ui.getProduct().getId();
            if (!productById.containsKey(pid)) {
                continue;
            }
            Set<Long> seen = seenItemsPerUser.computeIfAbsent(uid, k -> new HashSet<>());
            if (seen.add(pid)) {
                perUserOrdered.computeIfAbsent(uid, k -> new ArrayList<>()).add(ui);
            }
        }

        // Chronological Split per qualifying user: ~60% Train, ~20% Validation, ~20% Test
        Map<Long, List<UserInteraction>> trainByUser = new HashMap<>();
        Map<Long, Set<Long>> valByUser = new HashMap<>();
        Map<Long, Set<Long>> testByUser = new HashMap<>();

        for (Map.Entry<Long, List<UserInteraction>> entry : perUserOrdered.entrySet()) {
            List<UserInteraction> seq = entry.getValue();
            if (seq.size() < MIN_DISTINCT_ITEMS_PER_EVAL_USER) {
                continue;
            }
            int n = seq.size();
            int trainEnd = Math.max(2, (int) Math.floor(n * 0.6));
            int valEnd = Math.max(trainEnd + 1, (int) Math.floor(n * 0.8));
            if (valEnd >= n) {
                valEnd = n - 1;
            }
            if (trainEnd >= valEnd) {
                trainEnd = valEnd - 1;
            }

            List<UserInteraction> trainSeq = seq.subList(0, trainEnd);
            Set<Long> valSet = new LinkedHashSet<>();
            for (UserInteraction ui : seq.subList(trainEnd, valEnd)) {
                valSet.add(ui.getProduct().getId());
            }
            Set<Long> testSet = new LinkedHashSet<>();
            for (UserInteraction ui : seq.subList(valEnd, n)) {
                testSet.add(ui.getProduct().getId());
            }
            if (!trainSeq.isEmpty() && !valSet.isEmpty() && !testSet.isEmpty()) {
                trainByUser.put(entry.getKey(), trainSeq);
                valByUser.put(entry.getKey(), valSet);
                testByUser.put(entry.getKey(), testSet);
            }
        }

        if (trainByUser.size() < minEvaluatedUsers) {
            return new OfflineEvaluationReport(
                    false,
                    dataSourceLabel,
                    totalUsersCount,
                    totalInteractionsCount,
                    trainByUser.size(),
                    activeCatalog.size(),
                    null,
                    List.of(),
                    "Insufficient historical interaction data for reliable offline evaluation: "
                            + trainByUser.size() + " qualifying user(s) with >= " + MIN_DISTINCT_ITEMS_PER_EVAL_USER
                            + " distinct interactions (minimum required: " + minEvaluatedUsers + "). Total DB counts: "
                            + totalUsersCount + " users, " + totalInteractionsCount + " interactions."
            );
        }

        // Build train-only user weights and global train interaction popularity (zero validation/test leakage)
        Instant refNow = interactionsAscending.get(interactionsAscending.size() - 1).getTimestamp();
        if (refNow == null) {
            refNow = Instant.now();
        }

        Map<Long, Map<Long, Double>> trainUserItemWeights = new HashMap<>();
        Map<Long, Double> trainPopByProduct = new HashMap<>();
        for (Map.Entry<Long, List<UserInteraction>> e : trainByUser.entrySet()) {
            Map<Long, Double> wMap = new HashMap<>();
            for (UserInteraction ui : e.getValue()) {
                double baseW = ui.getWeight() > 0 ? ui.getWeight() : scoringConfig.weightFor(ui.getInteractionType());
                double decW = scoringConfig.recencyAdjustedWeight(baseW, ui.getTimestamp(), refNow);
                Long pid = ui.getProduct().getId();
                wMap.merge(pid, decW, Double::sum);
                trainPopByProduct.merge(pid, decW, Double::sum);
            }
            trainUserItemWeights.put(e.getKey(), wMap);
        }

        // Tune hybrid weights strictly on Validation split (maximizing NDCG@10)
        WeightCandidate bestWeights = tuneWeightsOnValidation(
                trainUserItemWeights,
                valByUser,
                trainPopByProduct,
                activeCatalog,
                productById,
                featureVectors
        );

        // Final evaluation on held-out Test split using Train (+Validation exposure excluded)
        Map<Long, Set<Long>> seenPriorToTest = new HashMap<>();
        for (Long uid : trainByUser.keySet()) {
            Set<Long> prior = new HashSet<>(trainUserItemWeights.get(uid).keySet());
            prior.addAll(valByUser.get(uid));
            seenPriorToTest.put(uid, prior);
        }

        List<OfflineEvaluationMetrics> comparison = List.of(
                evaluateStrategy("POPULARITY", new WeightCandidate(0.0, 0.0, 1.0, 0.0),
                        trainUserItemWeights, seenPriorToTest, testByUser, trainPopByProduct,
                        activeCatalog, productById, featureVectors),
                evaluateStrategy("CONTENT_BASED", new WeightCandidate(1.0, 0.0, 0.0, 0.0),
                        trainUserItemWeights, seenPriorToTest, testByUser, trainPopByProduct,
                        activeCatalog, productById, featureVectors),
                evaluateStrategy("COLLABORATIVE_FILTERING", new WeightCandidate(0.0, 1.0, 0.0, 0.0),
                        trainUserItemWeights, seenPriorToTest, testByUser, trainPopByProduct,
                        activeCatalog, productById, featureVectors),
                evaluateStrategy("HYBRID", bestWeights,
                        trainUserItemWeights, seenPriorToTest, testByUser, trainPopByProduct,
                        activeCatalog, productById, featureVectors)
        );

        return new OfflineEvaluationReport(
                true,
                dataSourceLabel,
                totalUsersCount,
                totalInteractionsCount,
                trainByUser.size(),
                activeCatalog.size(),
                new OfflineEvaluationReport.TunedWeights(
                        bestWeights.wContent(),
                        bestWeights.wCollab(),
                        bestWeights.wPop(),
                        bestWeights.wRecency()
                ),
                comparison,
                "Chronological offline evaluation completed across " + trainByUser.size()
                        + " qualifying user(s) without future-data leakage."
        );
    }

    private WeightCandidate tuneWeightsOnValidation(
            Map<Long, Map<Long, Double>> trainUserItemWeights,
            Map<Long, Set<Long>> valByUser,
            Map<Long, Double> trainPopByProduct,
            List<Product> catalog,
            Map<Long, Product> productById,
            Map<Long, Map<String, Double>> featureVectors) {

        WeightCandidate best = VALIDATION_GRID.get(0);
        double bestScore = -1.0;

        Map<Long, Set<Long>> excludeTrainOnly = new HashMap<>();
        trainUserItemWeights.forEach((uid, items) -> excludeTrainOnly.put(uid, items.keySet()));

        for (WeightCandidate candidate : VALIDATION_GRID) {
            OfflineEvaluationMetrics m = evaluateStrategy(
                    "VAL_TUNE",
                    candidate,
                    trainUserItemWeights,
                    excludeTrainOnly,
                    valByUser,
                    trainPopByProduct,
                    catalog,
                    productById,
                    featureVectors
            );
            if (m.ndcgAt10() > bestScore) {
                bestScore = m.ndcgAt10();
                best = candidate;
            }
        }
        return best;
    }

    private OfflineEvaluationMetrics evaluateStrategy(
            String strategyName,
            WeightCandidate weights,
            Map<Long, Map<Long, Double>> trainUserItemWeights,
            Map<Long, Set<Long>> excludedItemsByUser,
            Map<Long, Set<Long>> groundTruthByUser,
            Map<Long, Double> trainPopByProduct,
            List<Product> catalog,
            Map<Long, Product> productById,
            Map<Long, Map<String, Double>> featureVectors) {

        double sumP5 = 0, sumP10 = 0, sumR5 = 0, sumR10 = 0;
        double sumNdcg5 = 0, sumNdcg10 = 0, sumHr5 = 0, sumHr10 = 0, sumMrr = 0;
        double sumDiversity = 0;
        long totalLatencyNs = 0;
        Set<Long> coveredProducts = new HashSet<>();
        int count = 0;

        for (Map.Entry<Long, Set<Long>> entry : groundTruthByUser.entrySet()) {
            Long uid = entry.getKey();
            Set<Long> relevant = entry.getValue();
            Map<Long, Double> userTrainWeights = trainUserItemWeights.getOrDefault(uid, Map.of());
            Set<Long> excluded = excludedItemsByUser.getOrDefault(uid, Set.of());

            long t0 = System.nanoTime();

            Map<String, Double> userContentVec = new HashMap<>();
            for (Map.Entry<Long, Double> iw : userTrainWeights.entrySet()) {
                Map<String, Double> pv = featureVectors.get(iw.getKey());
                if (pv != null) {
                    pv.forEach((k, v) -> userContentVec.merge(k, v * iw.getValue(), Double::sum));
                }
            }

            Map<Long, Double> peerCf = computeTrainCollaborativeScores(uid, userTrainWeights, trainUserItemWeights);
            List<Product> candidates = catalog.stream()
                    .filter(p -> !excluded.contains(p.getId()))
                    .toList();

            List<RecommendationResponse> recs = hybridCore.rankHybrid(
                    userContentVec,
                    peerCf,
                    trainPopByProduct,
                    candidates,
                    p -> featureVectors.getOrDefault(p.getId(), Map.of()),
                    weights.wContent(),
                    weights.wCollab(),
                    weights.wPop(),
                    weights.wRecency(),
                    scoringConfig.getDiversityPenalty(),
                    10
            );

            totalLatencyNs += (System.nanoTime() - t0);

            List<Long> top10 = recs.stream().map(RecommendationResponse::productId).toList();
            List<Long> top5 = top10.stream().limit(5).toList();
            coveredProducts.addAll(top10);

            double p5 = precisionAtK(top5, relevant, 5);
            double p10 = precisionAtK(top10, relevant, 10);
            double r5 = recallAtK(top5, relevant);
            double r10 = recallAtK(top10, relevant);
            sumP5 += p5;
            sumP10 += p10;
            sumR5 += r5;
            sumR10 += r10;
            sumNdcg5 += ndcgAtK(top5, relevant, 5);
            sumNdcg10 += ndcgAtK(top10, relevant, 10);
            sumHr5 += top5.stream().anyMatch(relevant::contains) ? 1.0 : 0.0;
            sumHr10 += top10.stream().anyMatch(relevant::contains) ? 1.0 : 0.0;
            sumMrr += mrr(top10, relevant);
            sumDiversity += intraListDiversity(top10, featureVectors);
            count++;
        }

        if (count == 0) {
            return new OfflineEvaluationMetrics(strategyName, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        double avgP5 = sumP5 / count;
        double avgP10 = sumP10 / count;
        double avgR5 = sumR5 / count;
        double avgR10 = sumR10 / count;
        double f1At5 = (avgP5 + avgR5) > 0 ? (2.0 * avgP5 * avgR5) / (avgP5 + avgR5) : 0.0;
        double f1At10 = (avgP10 + avgR10) > 0 ? (2.0 * avgP10 * avgR10) / (avgP10 + avgR10) : 0.0;
        double coverage = catalog.isEmpty() ? 0.0 : (double) coveredProducts.size() / catalog.size();
        double meanLatencyMs = (totalLatencyNs / 1_000_000.0) / count;

        return new OfflineEvaluationMetrics(
                strategyName,
                round4(avgP5),
                round4(avgP10),
                round4(avgR5),
                round4(avgR10),
                round4(f1At5),
                round4(f1At10),
                round4(sumNdcg5 / count),
                round4(sumNdcg10 / count),
                round4(sumHr5 / count),
                round4(sumHr10 / count),
                round4(sumMrr / count),
                round4(coverage),
                round4(sumDiversity / count),
                round4(meanLatencyMs),
                count
        );
    }

    private Map<Long, Double> computeTrainCollaborativeScores(
            Long targetUid,
            Map<Long, Double> targetTrainWeights,
            Map<Long, Map<Long, Double>> allTrainUsers) {
        Map<Long, Map<Long, Double>> peers = new HashMap<>();
        allTrainUsers.forEach((uid, map) -> {
            if (!uid.equals(targetUid)) {
                peers.put(uid, map);
            }
        });
        return hybridCore.computeUserBasedCollaborativeScores(targetTrainWeights, peers);
    }

    public static double precisionAtK(List<Long> recommended, Set<Long> relevant, int k) {
        if (k <= 0 || recommended.isEmpty()) return 0.0;
        long hits = recommended.stream().limit(k).filter(relevant::contains).count();
        return (double) hits / k;
    }

    public static double recallAtK(List<Long> recommended, Set<Long> relevant) {
        if (relevant.isEmpty() || recommended.isEmpty()) return 0.0;
        long hits = recommended.stream().filter(relevant::contains).count();
        return (double) hits / relevant.size();
    }

    public static double ndcgAtK(List<Long> recommended, Set<Long> relevant, int k) {
        if (relevant.isEmpty() || recommended.isEmpty() || k <= 0) return 0.0;
        double dcg = 0.0;
        int limit = Math.min(k, recommended.size());
        for (int i = 0; i < limit; i++) {
            if (relevant.contains(recommended.get(i))) {
                dcg += 1.0 / (Math.log(i + 2.0) / Math.log(2.0));
            }
        }
        int idealHits = Math.min(k, relevant.size());
        double idcg = 0.0;
        for (int i = 0; i < idealHits; i++) {
            idcg += 1.0 / (Math.log(i + 2.0) / Math.log(2.0));
        }
        return idcg > 0.0 ? dcg / idcg : 0.0;
    }

    public static double mrr(List<Long> recommended, Set<Long> relevant) {
        for (int i = 0; i < recommended.size(); i++) {
            if (relevant.contains(recommended.get(i))) {
                return 1.0 / (i + 1.0);
            }
        }
        return 0.0;
    }

    private double intraListDiversity(List<Long> recommended, Map<Long, Map<String, Double>> featureVectors) {
        if (recommended.size() < 2) {
            return 0.0;
        }
        double simSum = 0.0;
        int pairs = 0;
        for (int i = 0; i < recommended.size(); i++) {
            for (int j = i + 1; j < recommended.size(); j++) {
                simSum += cosineSimilarity.calculate(
                        featureVectors.getOrDefault(recommended.get(i), Map.of()),
                        featureVectors.getOrDefault(recommended.get(j), Map.of())
                );
                pairs++;
            }
        }
        return pairs == 0 ? 0.0 : Math.max(0.0, 1.0 - (simSum / pairs));
    }

    private double round4(double val) {
        return Math.round(val * 10000.0) / 10000.0;
    }
}
