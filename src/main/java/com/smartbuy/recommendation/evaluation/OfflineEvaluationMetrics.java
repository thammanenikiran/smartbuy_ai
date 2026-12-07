package com.smartbuy.recommendation.evaluation;

public record OfflineEvaluationMetrics(
        String algorithmName,
        double precisionAt5,
        double precisionAt10,
        double recallAt5,
        double recallAt10,
        double f1At5,
        double f1At10,
        double ndcgAt5,
        double ndcgAt10,
        double hitRateAt5,
        double hitRateAt10,
        double mrr,
        double catalogCoverage,
        double diversity,
        double meanLatencyMs,
        int evaluatedUsers
) {
}
