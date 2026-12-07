package com.smartbuy.dto.response;

import com.smartbuy.entity.Coupon;

import java.math.BigDecimal;
import java.time.Instant;

public record CouponResponse(
        Long id,
        String code,
        String description,
        String discountType,
        BigDecimal discountValue,
        BigDecimal minOrderAmount,
        BigDecimal maxDiscountAmount,
        Instant expiryDate,
        int usageLimit,
        int timesUsed,
        boolean active
) {
    public static CouponResponse fromEntity(Coupon c) {
        return new CouponResponse(
                c.getId(),
                c.getCode(),
                c.getDescription(),
                c.getDiscountType().name(),
                c.getDiscountValue(),
                c.getMinOrderAmount(),
                c.getMaxDiscountAmount(),
                c.getExpiryDate(),
                c.getUsageLimit(),
                c.getTimesUsed(),
                c.isActive()
        );
    }
}
