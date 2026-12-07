package com.smartbuy.service;

import com.smartbuy.dto.response.WishlistItemResponse;

import java.util.List;

public interface WishlistService {

    List<WishlistItemResponse> getWishlist(String userEmail);

    WishlistItemResponse addToWishlist(String userEmail, Long productId);

    void removeFromWishlist(String userEmail, Long itemId);
}
