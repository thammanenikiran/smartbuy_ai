package com.smartbuy.dto.response;

import com.smartbuy.entity.CartItem;
import com.smartbuy.entity.Product;
import com.smartbuy.entity.ProductImage;

import java.math.BigDecimal;

public record CartItemResponse(
        Long id,
        Long productId,
        String sku,
        String productName,
        BigDecimal unitPrice,
        BigDecimal effectivePrice,
        int quantity,
        BigDecimal itemSubtotal,
        boolean inStock,
        int availableStock,
        String primaryImageUrl
) {
    public static CartItemResponse fromEntity(CartItem item) {
        Product p = item.getProduct();
        BigDecimal effective = p.getEffectivePrice();
        BigDecimal subtotal = effective.multiply(BigDecimal.valueOf(item.getQuantity()));

        String image = p.getImages().stream()
                .filter(ProductImage::isPrimary)
                .findFirst()
                .map(ProductImage::getImageUrl)
                .orElse(p.getImages().isEmpty() ? null : p.getImages().get(0).getImageUrl());

        return new CartItemResponse(
                item.getId(),
                p.getId(),
                p.getSku(),
                p.getName(),
                p.getPrice(),
                effective,
                item.getQuantity(),
                subtotal,
                p.getAvailableStock() >= item.getQuantity(),
                p.getAvailableStock(),
                image
        );
    }
}
