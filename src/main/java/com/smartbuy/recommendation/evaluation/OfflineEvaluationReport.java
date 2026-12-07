package com.smartbuy.recommendation.evaluation;

import java.util.List;

public record OfflineEvaluationReport(
        boolean sufficientData,
        String dataSourceLabel,
        long totalUsersInDataset,
        long totalInteractionsInDataset,
        int evaluatedUsersCount,
        int catalogSize,
        TunedWeights tunedWeights,
        List<OfflineEvaluationMetrics> results,
        String message
) {
    public record TunedWeights(
            double contentWeight,
            double collaborativeWeight,
            double popularityWeight,
            double recencyWeight
    ) {}
}
