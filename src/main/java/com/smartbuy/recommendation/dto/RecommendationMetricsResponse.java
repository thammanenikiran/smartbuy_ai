package com.smartbuy.recommendation.dto;

public record RecommendationMetricsResponse(
        long totalImpressions,
        long totalClicks,
        double clickThroughRate,
        long totalPurchases,
        double conversionRate,
        boolean insufficientData,
        String message
) {
}
