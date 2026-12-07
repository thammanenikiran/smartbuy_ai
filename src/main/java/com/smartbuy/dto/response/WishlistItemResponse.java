package com.smartbuy.dto.response;

import com.smartbuy.entity.WishlistItem;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record WishlistItemResponse(
        Long id,
        Long productId,
        String sku,
        String productName,
        BigDecimal price,
        BigDecimal effectivePrice,
        int availableStock,
        boolean inStock,
        String primaryImageUrl,
        LocalDateTime addedAt
) {
    public static WishlistItemResponse fromEntity(WishlistItem item) {
        ProductResponse pr = ProductResponse.fromEntity(item.getProduct());
        return new WishlistItemResponse(
                item.getId(),
                item.getProduct().getId(),
                pr.sku(),
                pr.name(),
                pr.price(),
                pr.effectivePrice(),
                pr.availableStock(),
                pr.inStock(),
                pr.primaryImageUrl(),
                item.getAddedAt()
        );
    }
}
