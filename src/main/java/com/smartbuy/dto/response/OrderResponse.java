package com.smartbuy.dto.response;

import com.smartbuy.entity.Order;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderResponse(
        Long id,
        String orderNumber,
        String customerEmail,
        String customerName,
        String status,
        String paymentStatus,
        String paymentMethod,
        String deliveryAddressSnapshot,
        BigDecimal subtotal,
        BigDecimal discountAmount,
        BigDecimal deliveryCharge,
        BigDecimal taxAmount,
        BigDecimal totalAmount,
        String currency,
        List<OrderItemResponse> items,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static OrderResponse fromEntity(Order o) {
        List<OrderItemResponse> items = o.getItems().stream()
                .map(OrderItemResponse::fromEntity)
                .toList();

        return new OrderResponse(
                o.getId(),
                o.getOrderNumber(),
                o.getUser().getEmail(),
                o.getUser().getFullName(),
                o.getStatus().name(),
                o.getPaymentStatus().name(),
                o.getPaymentMethod(),
                o.getDeliveryAddressSnapshot(),
                o.getSubtotal(),
                o.getDiscountAmount(),
                o.getDeliveryCharge(),
                o.getTaxAmount(),
                o.getTotalAmount(),
                o.getCurrency(),
                items,
                o.getCreatedAt(),
                o.getUpdatedAt()
        );
    }
}
