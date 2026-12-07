package com.smartbuy.service.impl;

import com.smartbuy.dto.request.ApplyCouponRequest;
import com.smartbuy.dto.request.CartItemAddRequest;
import com.smartbuy.dto.request.CartItemUpdateRequest;
import com.smartbuy.dto.response.CartItemResponse;
import com.smartbuy.dto.response.CartResponse;
import com.smartbuy.entity.*;
import com.smartbuy.exception.InsufficientStockException;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.recommendation.service.InteractionTrackingService;
import com.smartbuy.repository.*;
import com.smartbuy.service.CartService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class CartServiceImpl implements CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CouponRepository couponRepository;
    private final CouponRedemptionRepository redemptionRepository;

    @Autowired(required = false)
    private InteractionTrackingService interactionTrackingService;

    @Value("${app.order.free-delivery-threshold:500.00}")
    private BigDecimal freeDeliveryThreshold = new BigDecimal("500.00");

    @Value("${app.order.default-delivery-charge:50.00}")
    private BigDecimal defaultDeliveryCharge = new BigDecimal("50.00");

    @Value("${app.order.tax-rate:0.00}")
    private BigDecimal taxRate = BigDecimal.ZERO; // e.g. 0.05 for 5% GST

    public CartServiceImpl(
            CartRepository cartRepository,
            CartItemRepository cartItemRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            CouponRepository couponRepository,
            CouponRedemptionRepository redemptionRepository) {
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.couponRepository = couponRepository;
        this.redemptionRepository = redemptionRepository;
    }

    private Cart getOrCreateCart(User user) {
        return cartRepository.findByUser(user)
                .orElseGet(() -> cartRepository.save(new Cart(user)));
    }

    private User getUserByEmail(String email) {
        return userRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
    }

    @Override
    @Transactional
    public CartResponse getCart(String userEmail) {
        User user = getUserByEmail(userEmail);
        Cart cart = getOrCreateCart(user);
        return calculateCart(cart, user);
    }

    @Override
    @Transactional
    public CartResponse addItem(String userEmail, CartItemAddRequest request) {
        User user = getUserByEmail(userEmail);
        Cart cart = getOrCreateCart(user);

        Product product = productRepository.findByIdAndArchivedFalse(request.getProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + request.getProductId()));

        if (!product.isActive()) {
            throw new InvalidOperationException("Product is currently unavailable");
        }

        CartItem existing = cartItemRepository.findByCartAndProduct(cart, product).orElse(null);
        int targetQuantity = request.getQuantity();
        if (existing != null) {
            targetQuantity += existing.getQuantity();
        }

        if (targetQuantity > product.getAvailableStock()) {
            throw new InsufficientStockException("Insufficient stock for product " + product.getName()
                    + ". Requested: " + targetQuantity + ", Available: " + product.getAvailableStock());
        }

        if (existing != null) {
            existing.setQuantity(targetQuantity);
            cartItemRepository.save(existing);
        } else {
            CartItem newItem = new CartItem(cart, product, targetQuantity);
            cartItemRepository.save(newItem);
            cart.getItems().add(newItem);
        }

        if (interactionTrackingService != null) {
            interactionTrackingService.recordCartAdd(user, product);
        }

        return calculateCart(cart, user);
    }

    @Override
    @Transactional
    public CartResponse updateItemQuantity(String userEmail, Long cartItemId, CartItemUpdateRequest request) {
        User user = getUserByEmail(userEmail);
        Cart cart = getOrCreateCart(user);

        CartItem item = cartItemRepository.findByIdAndCart(cartItemId, cart)
                .orElseThrow(() -> new ResourceNotFoundException("Cart item not found or does not belong to you"));

        Product product = item.getProduct();
        if (request.getQuantity() > product.getAvailableStock()) {
            throw new InsufficientStockException("Insufficient stock for product " + product.getName()
                    + ". Requested: " + request.getQuantity() + ", Available: " + product.getAvailableStock());
        }

        item.setQuantity(request.getQuantity());
        cartItemRepository.save(item);

        return calculateCart(cart, user);
    }

    @Override
    @Transactional
    public CartResponse removeItem(String userEmail, Long cartItemId) {
        User user = getUserByEmail(userEmail);
        Cart cart = getOrCreateCart(user);

        CartItem item = cartItemRepository.findByIdAndCart(cartItemId, cart)
                .orElseThrow(() -> new ResourceNotFoundException("Cart item not found or does not belong to you"));

        cart.getItems().remove(item);
        cartItemRepository.delete(item);

        return calculateCart(cart, user);
    }

    @Override
    @Transactional
    public void clearCart(String userEmail) {
        User user = getUserByEmail(userEmail);
        Cart cart = getOrCreateCart(user);
        cartItemRepository.deleteAll(cart.getItems());
        cart.getItems().clear();
        cart.setAppliedCoupon(null);
        cartRepository.save(cart);
    }

    @Override
    @Transactional
    public CartResponse applyCoupon(String userEmail, ApplyCouponRequest request) {
        User user = getUserByEmail(userEmail);
        Cart cart = getOrCreateCart(user);

        String code = request.getCouponCode().trim().toUpperCase(Locale.ROOT);
        Coupon coupon = couponRepository.findByCodeIgnoreCaseAndActiveTrue(code)
                .orElseThrow(() -> new InvalidOperationException("Invalid or inactive coupon code: " + code));

        if (coupon.getExpiryDate().isBefore(Instant.now())) {
            throw new InvalidOperationException("Coupon has expired");
        }

        if (coupon.getTimesUsed() >= coupon.getUsageLimit()) {
            throw new InvalidOperationException("Coupon usage limit reached");
        }

        long userRedemptions = redemptionRepository.countByCouponAndUser(coupon, user);
        if (userRedemptions >= coupon.getPerUserLimit()) {
            throw new InvalidOperationException("You have already used this coupon the maximum allowed times");
        }

        // Calculate subtotal to verify minimum order requirement
        BigDecimal subtotal = calculateSubtotal(cart);
        if (coupon.getMinOrderAmount() != null && subtotal.compareTo(coupon.getMinOrderAmount()) < 0) {
            throw new InvalidOperationException("Coupon requires a minimum order amount of INR " + coupon.getMinOrderAmount()
                    + " (current subtotal: INR " + subtotal + ")");
        }

        cart.setAppliedCoupon(coupon);
        cartRepository.save(cart);

        return calculateCart(cart, user);
    }

    @Override
    @Transactional
    public CartResponse removeCoupon(String userEmail) {
        User user = getUserByEmail(userEmail);
        Cart cart = getOrCreateCart(user);
        cart.setAppliedCoupon(null);
        cartRepository.save(cart);
        return calculateCart(cart, user);
    }

    private BigDecimal calculateSubtotal(Cart cart) {
        BigDecimal subtotal = BigDecimal.ZERO;
        List<CartItem> items = cartItemRepository.findByCartOrderByCreatedAtDesc(cart);
        for (CartItem item : items) {
            BigDecimal effective = item.getProduct().getEffectivePrice();
            subtotal = subtotal.add(effective.multiply(BigDecimal.valueOf(item.getQuantity())));
        }
        return subtotal.setScale(2, RoundingMode.HALF_UP);
    }

    private CartResponse calculateCart(Cart cart, User user) {
        List<CartItem> items = cartItemRepository.findByCartOrderByCreatedAtDesc(cart);
        List<CartItemResponse> itemResponses = items.stream()
                .map(CartItemResponse::fromEntity)
                .toList();

        BigDecimal subtotal = BigDecimal.ZERO;
        int totalItems = 0;
        for (CartItem item : items) {
            BigDecimal effective = item.getProduct().getEffectivePrice();
            subtotal = subtotal.add(effective.multiply(BigDecimal.valueOf(item.getQuantity())));
            totalItems += item.getQuantity();
        }
        subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);

        BigDecimal couponDiscount = BigDecimal.ZERO;
        String couponCode = null;

        if (cart.getAppliedCoupon() != null) {
            Coupon coupon = cart.getAppliedCoupon();
            // Validate if coupon is still valid for this subtotal
            if (coupon.isActive() && coupon.getExpiryDate().isAfter(Instant.now())
                    && (coupon.getMinOrderAmount() == null || subtotal.compareTo(coupon.getMinOrderAmount()) >= 0)) {

                couponCode = coupon.getCode();
                if (coupon.getDiscountType() == Coupon.DiscountType.PERCENTAGE) {
                    BigDecimal calculated = subtotal.multiply(coupon.getDiscountValue().divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP));
                    if (coupon.getMaxDiscountAmount() != null && calculated.compareTo(coupon.getMaxDiscountAmount()) > 0) {
                        calculated = coupon.getMaxDiscountAmount();
                    }
                    couponDiscount = calculated.setScale(2, RoundingMode.HALF_UP);
                } else {
                    couponDiscount = coupon.getDiscountValue().min(subtotal).setScale(2, RoundingMode.HALF_UP);
                }
            } else {
                // Remove coupon if condition no longer holds
                cart.setAppliedCoupon(null);
                cartRepository.save(cart);
            }
        }

        BigDecimal deliveryCharge = BigDecimal.ZERO;
        if (totalItems > 0 && subtotal.compareTo(freeDeliveryThreshold) < 0) {
            deliveryCharge = defaultDeliveryCharge;
        }

        BigDecimal taxableAmount = subtotal.subtract(couponDiscount).max(BigDecimal.ZERO);
        BigDecimal taxAmount = taxableAmount.multiply(taxRate).setScale(2, RoundingMode.HALF_UP);

        BigDecimal finalPayableAmount = taxableAmount.add(deliveryCharge).add(taxAmount).setScale(2, RoundingMode.HALF_UP);

        return new CartResponse(
                cart.getId(),
                itemResponses,
                totalItems,
                subtotal,
                couponCode,
                couponDiscount,
                deliveryCharge,
                taxAmount,
                finalPayableAmount
        );
    }
}
