package com.smartbuy.controller.customer;

import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.WishlistItemResponse;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.service.WishlistService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/wishlist")
@Tag(name = "Wishlist", description = "Customer Wishlist Management")
public class WishlistController {

    private final WishlistService wishlistService;

    public WishlistController(WishlistService wishlistService) {
        this.wishlistService = wishlistService;
    }

    @GetMapping
    @Operation(summary = "Get current customer's wishlist")
    public ResponseEntity<ApiResponse<List<WishlistItemResponse>>> getWishlist(Authentication auth) {
        return ResponseEntity.ok(ApiResponse.ok(wishlistService.getWishlist(auth.getName())));
    }

    @PostMapping("/items")
    @Operation(summary = "Add a product to wishlist")
    public ResponseEntity<ApiResponse<WishlistItemResponse>> addToWishlist(
            Authentication auth,
            @RequestBody Map<String, Long> body) {
        Long productId = body != null ? body.get("productId") : null;
        if (productId == null) {
            throw new InvalidOperationException("Product ID is required");
        }
        WishlistItemResponse item = wishlistService.addToWishlist(auth.getName(), productId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Product added to wishlist", item));
    }

    @DeleteMapping("/items/{id}")
    @Operation(summary = "Remove item from wishlist")
    public ResponseEntity<ApiResponse<Void>> removeFromWishlist(
            Authentication auth,
            @PathVariable Long id) {
        wishlistService.removeFromWishlist(auth.getName(), id);
        return ResponseEntity.ok(ApiResponse.ok("Item removed from wishlist", null));
    }
}
