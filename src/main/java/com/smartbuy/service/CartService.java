package com.smartbuy.service;

import com.smartbuy.dto.request.ApplyCouponRequest;
import com.smartbuy.dto.request.CartItemAddRequest;
import com.smartbuy.dto.request.CartItemUpdateRequest;
import com.smartbuy.dto.response.CartResponse;

public interface CartService {

    CartResponse getCart(String userEmail);

    CartResponse addItem(String userEmail, CartItemAddRequest request);

    CartResponse updateItemQuantity(String userEmail, Long cartItemId, CartItemUpdateRequest request);

    CartResponse removeItem(String userEmail, Long cartItemId);

    void clearCart(String userEmail);

    CartResponse applyCoupon(String userEmail, ApplyCouponRequest request);

    CartResponse removeCoupon(String userEmail);
}
