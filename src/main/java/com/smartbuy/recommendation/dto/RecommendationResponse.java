package com.smartbuy.recommendation.dto;

import com.smartbuy.dto.response.ProductResponse;

import java.math.BigDecimal;

public record RecommendationResponse(
        Long productId,
        String sku,
        String name,
        String categoryName,
        String brandName,
        BigDecimal price,
        BigDecimal effectivePrice,
        String primaryImageUrl,
        double score,
        String explanation
) {
    public static RecommendationResponse of(ProductResponse p, double score, String explanation) {
        return new RecommendationResponse(
                p.id(),
                p.sku(),
                p.name(),
                p.categoryName(),
                p.brandName(),
                p.price(),
                p.effectivePrice(),
                p.primaryImageUrl(),
                Math.round(score * 1000.0) / 1000.0,
                explanation
        );
    }
}
