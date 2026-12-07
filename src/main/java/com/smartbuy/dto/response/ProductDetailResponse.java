package com.smartbuy.dto.response;

import com.smartbuy.entity.Product;
import com.smartbuy.entity.ProductImage;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record ProductDetailResponse(
        Long id,
        String sku,
        String name,
        String description,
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
        String tags,
        String attributesJson,
        List<String> imageUrls,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ProductDetailResponse fromEntity(Product p) {
        List<String> images = p.getImages().stream()
                .map(ProductImage::getImageUrl)
                .toList();

        return new ProductDetailResponse(
                p.getId(),
                p.getSku(),
                p.getName(),
                p.getDescription(),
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
                p.getTags(),
                p.getAttributesJson(),
                images,
                p.isActive(),
                p.getCreatedAt(),
                p.getUpdatedAt()
        );
    }
}
