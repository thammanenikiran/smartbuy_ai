package com.smartbuy.service.impl;

import com.smartbuy.dto.request.CouponCreateRequest;
import com.smartbuy.dto.response.CouponResponse;
import com.smartbuy.entity.Coupon;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.CouponRepository;
import com.smartbuy.service.CouponService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

@Service
public class CouponServiceImpl implements CouponService {

    private final CouponRepository couponRepository;

    public CouponServiceImpl(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    @Override
    @Transactional
    public CouponResponse createCoupon(CouponCreateRequest request) {
        String code = request.getCode().trim().toUpperCase(Locale.ROOT);
        if (couponRepository.existsByCodeIgnoreCase(code)) {
            throw new DuplicateResourceException("Coupon code already exists: " + code);
        }

        Coupon coupon = new Coupon();
        coupon.setCode(code);
        coupon.setDescription(request.getDescription());
        coupon.setDiscountType(request.getDiscountType());
        coupon.setDiscountValue(request.getDiscountValue());
        coupon.setMinOrderAmount(request.getMinOrderAmount() != null ? request.getMinOrderAmount() : java.math.BigDecimal.ZERO);
        coupon.setMaxDiscountAmount(request.getMaxDiscountAmount());
        coupon.setExpiryDate(Instant.now().plus(request.getValidDays(), ChronoUnit.DAYS));
        coupon.setUsageLimit(request.getUsageLimit());
        coupon.setPerUserLimit(request.getPerUserLimit());
        coupon.setTimesUsed(0);
        coupon.setActive(true);

        return CouponResponse.fromEntity(couponRepository.save(coupon));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CouponResponse> getAllCoupons() {
        return couponRepository.findAll().stream()
                .map(CouponResponse::fromEntity)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CouponResponse getCouponById(Long id) {
        return couponRepository.findById(id)
                .map(CouponResponse::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("Coupon not found with ID: " + id));
    }

    @Override
    @Transactional
    public CouponResponse updateCouponStatus(Long id, boolean active) {
        Coupon coupon = couponRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Coupon not found with ID: " + id));
        coupon.setActive(active);
        return CouponResponse.fromEntity(couponRepository.save(coupon));
    }
}
