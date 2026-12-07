package com.smartbuy.controller.cart;

import com.smartbuy.dto.request.ApplyCouponRequest;
import com.smartbuy.dto.request.CartItemAddRequest;
import com.smartbuy.dto.request.CartItemUpdateRequest;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.CartResponse;
import com.smartbuy.service.CartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cart")
@Tag(name = "Shopping Cart", description = "Customer Persistent Shopping Cart and Coupon APIs")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    @Operation(summary = "View current shopping cart with price breakdowns")
    public ResponseEntity<ApiResponse<CartResponse>> getCart(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(cartService.getCart(authentication.getName())));
    }

    @PostMapping("/items")
    @Operation(summary = "Add a product to cart")
    public ResponseEntity<ApiResponse<CartResponse>> addItem(
            Authentication authentication,
            @Valid @RequestBody CartItemAddRequest request) {
        CartResponse cart = cartService.addItem(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Item added to cart", cart));
    }

    @PutMapping("/items/{id}")
    @Operation(summary = "Update quantity of a cart item")
    public ResponseEntity<ApiResponse<CartResponse>> updateItemQuantity(
            Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody CartItemUpdateRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Cart updated",
                cartService.updateItemQuantity(authentication.getName(), id, request)
        ));
    }

    @DeleteMapping("/items/{id}")
    @Operation(summary = "Remove an item from cart")
    public ResponseEntity<ApiResponse<CartResponse>> removeItem(
            Authentication authentication,
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Item removed",
                cartService.removeItem(authentication.getName(), id)
        ));
    }

    @DeleteMapping
    @Operation(summary = "Clear all items from shopping cart")
    public ResponseEntity<ApiResponse<Void>> clearCart(Authentication authentication) {
        cartService.clearCart(authentication.getName());
        return ResponseEntity.ok(ApiResponse.ok("Shopping cart cleared", null));
    }

    @PostMapping("/coupon")
    @Operation(summary = "Apply a promotional coupon to cart")
    public ResponseEntity<ApiResponse<CartResponse>> applyCoupon(
            Authentication authentication,
            @Valid @RequestBody ApplyCouponRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Coupon applied successfully",
                cartService.applyCoupon(authentication.getName(), request)
        ));
    }

    @DeleteMapping("/coupon")
    @Operation(summary = "Remove applied coupon from cart")
    public ResponseEntity<ApiResponse<CartResponse>> removeCoupon(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Coupon removed",
                cartService.removeCoupon(authentication.getName())
        ));
    }
}
