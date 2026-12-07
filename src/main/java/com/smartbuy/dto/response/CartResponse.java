package com.smartbuy.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record CartResponse(
        Long cartId,
        List<CartItemResponse> items,
        int totalItems,
        BigDecimal subtotal,
        String couponCode,
        BigDecimal couponDiscount,
        BigDecimal deliveryCharge,
        BigDecimal taxAmount,
        BigDecimal finalPayableAmount
) {
}
