package com.smartbuy.service;

import com.smartbuy.dto.request.CouponCreateRequest;
import com.smartbuy.dto.response.CouponResponse;

import java.util.List;

public interface CouponService {

    CouponResponse createCoupon(CouponCreateRequest request);

    List<CouponResponse> getAllCoupons();

    CouponResponse getCouponById(Long id);

    CouponResponse updateCouponStatus(Long id, boolean active);
}
