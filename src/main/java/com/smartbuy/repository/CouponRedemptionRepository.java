package com.smartbuy.repository;

import com.smartbuy.entity.Coupon;
import com.smartbuy.entity.CouponRedemption;
import com.smartbuy.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CouponRedemptionRepository extends JpaRepository<CouponRedemption, Long> {

    long countByCouponAndUser(Coupon coupon, User user);
}
