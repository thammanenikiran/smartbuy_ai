package com.smartbuy.dto.response;

import com.smartbuy.entity.OrderItem;

import java.math.BigDecimal;

public record OrderItemResponse(
        Long id,
        Long productId,
        String productSku,
        String productName,
        BigDecimal unitPrice,
        BigDecimal discountAmount,
        BigDecimal effectivePrice,
        int quantity,
        BigDecimal itemTotal
) {
    public static OrderItemResponse fromEntity(OrderItem item) {
        return new OrderItemResponse(
                item.getId(),
                item.getProduct() != null ? item.getProduct().getId() : null,
                item.getProductSku(),
                item.getProductName(),
                item.getUnitPrice(),
                item.getDiscountAmount(),
                item.getEffectivePrice(),
                item.getQuantity(),
                item.getItemTotal()
        );
    }
}
