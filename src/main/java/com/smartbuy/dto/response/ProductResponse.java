package com.smartbuy.dto.response;

import com.smartbuy.entity.Product;
import com.smartbuy.entity.ProductImage;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ProductResponse(
        Long id,
        String sku,
        String name,
        String categoryName,
        Long categoryId,
        String brandName,
        Long brandId,
        BigDecimal price,
        BigDecimal discountPercentage,
        BigDecimal effectivePrice,
        int stockQuantity,
        int availableStock,
        boolean inStock,
        double averageRating,
        int reviewCount,
        String primaryImageUrl,
        boolean active,
        LocalDateTime createdAt
) {
    public static ProductResponse fromEntity(Product p) {
        String primaryImage = p.getImages().stream()
                .filter(ProductImage::isPrimary)
                .findFirst()
                .map(ProductImage::getImageUrl)
                .orElse(p.getImages().isEmpty() ? null : p.getImages().get(0).getImageUrl());

        return new ProductResponse(
                p.getId(),
                p.getSku(),
                p.getName(),
                p.getCategory() != null ? p.getCategory().getName() : null,
                p.getCategory() != null ? p.getCategory().getId() : null,
                p.getBrand() != null ? p.getBrand().getName() : null,
                p.getBrand() != null ? p.getBrand().getId() : null,
                p.getPrice(),
                p.getDiscountPercentage(),
                p.getEffectivePrice(),
                p.getStockQuantity(),
                p.getAvailableStock(),
                p.getAvailableStock() > 0,
                p.getAverageRating(),
                p.getReviewCount(),
                primaryImage,
                p.isActive(),
                p.getCreatedAt()
        );
    }
}
