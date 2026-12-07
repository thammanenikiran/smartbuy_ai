package com.smartbuy.dto.request;

import jakarta.validation.constraints.NotBlank;

public class ApplyCouponRequest {

    @NotBlank(message = "Coupon code is required")
    private String couponCode;

    public String getCouponCode() {
        return couponCode;
    }

    public void setCouponCode(String couponCode) {
        this.couponCode = couponCode;
    }
}
