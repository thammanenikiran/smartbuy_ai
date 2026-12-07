package com.smartbuy.controller.admin;

import com.smartbuy.dto.request.CouponCreateRequest;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.CouponResponse;
import com.smartbuy.service.CouponService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/coupons")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Coupons", description = "Promotional Coupon Management APIs")
public class AdminCouponController {

    private final CouponService couponService;

    public AdminCouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @PostMapping
    @Operation(summary = "Create a new discount coupon")
    public ResponseEntity<ApiResponse<CouponResponse>> createCoupon(
            @Valid @RequestBody CouponCreateRequest request) {
        CouponResponse created = couponService.createCoupon(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Coupon created successfully", created));
    }

    @GetMapping
    @Operation(summary = "List all coupons")
    public ResponseEntity<ApiResponse<List<CouponResponse>>> getAllCoupons() {
        return ResponseEntity.ok(ApiResponse.ok(couponService.getAllCoupons()));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Activate or deactivate a coupon")
    public ResponseEntity<ApiResponse<CouponResponse>> updateStatus(
            @PathVariable Long id,
            @RequestBody Map<String, Boolean> body) {
        boolean active = body.getOrDefault("active", true);
        CouponResponse updated = couponService.updateCouponStatus(id, active);
        return ResponseEntity.ok(ApiResponse.ok("Coupon status updated", updated));
    }
}
