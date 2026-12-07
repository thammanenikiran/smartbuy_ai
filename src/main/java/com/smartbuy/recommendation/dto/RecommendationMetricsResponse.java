package com.smartbuy.recommendation.dto;

import java.util.List;

public record RecommendationMetricsResponse(
        long totalImpressions,
        long totalClicks,
        double clickThroughRate,
        long totalCartAdditions,
        long totalPurchases,
        double conversionRate,
        long engagedCustomers,
        double customerEngagementRate,
        List<ProductStatItem> mostRecommendedProducts,
        List<ProductStatItem> mostClickedProducts,
        boolean insufficientData,
        String message
) {
    public record ProductStatItem(
            Long productId,
            String sku,
            String name,
            long count
    ) {}
}
