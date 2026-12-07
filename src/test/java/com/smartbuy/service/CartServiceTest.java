package com.smartbuy.service;

import com.smartbuy.dto.request.ApplyCouponRequest;
import com.smartbuy.dto.request.CartItemAddRequest;
import com.smartbuy.dto.response.CartResponse;
import com.smartbuy.entity.Cart;
import com.smartbuy.entity.CartItem;
import com.smartbuy.entity.Coupon;
import com.smartbuy.entity.Product;
import com.smartbuy.entity.User;
import com.smartbuy.exception.InsufficientStockException;
import com.smartbuy.repository.*;
import com.smartbuy.service.impl.CartServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CouponRepository couponRepository;

    @Mock
    private CouponRedemptionRepository redemptionRepository;

    private CartService cartService;
    private User testUser;
    private Cart testCart;
    private Product testProduct;

    @BeforeEach
    void setUp() {
        cartService = new CartServiceImpl(
                cartRepository,
                cartItemRepository,
                productRepository,
                userRepository,
                couponRepository,
                redemptionRepository
        );

        testUser = new User();
        testUser.setEmail("cart-user@smartbuy.ai");
        testUser.setActive(true);

        testCart = new Cart(testUser);

        testProduct = new Product();
        testProduct.setId(10L);
        testProduct.setName("Wireless Mouse");
        testProduct.setPrice(new BigDecimal("1000.00"));
        testProduct.setDiscountPercentage(new BigDecimal("10.00")); // effective: 900.00
        testProduct.setStockQuantity(5);
        testProduct.setReservedStock(0);
        testProduct.setActive(true);
        testProduct.setArchived(false);
    }

    @Test
    @DisplayName("Add item to cart checks stock and calculates prices")
    void testAddItemSuccess() {
        when(userRepository.findByEmail("cart-user@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(cartRepository.findByUser(testUser)).thenReturn(Optional.of(testCart));
        when(productRepository.findByIdAndArchivedFalse(10L)).thenReturn(Optional.of(testProduct));
        when(cartItemRepository.findByCartAndProduct(testCart, testProduct)).thenReturn(Optional.empty());

        CartItem item = new CartItem(testCart, testProduct, 2);
        when(cartItemRepository.save(any(CartItem.class))).thenReturn(item);
        when(cartItemRepository.findByCartOrderByCreatedAtDesc(testCart)).thenReturn(List.of(item));

        CartItemAddRequest request = new CartItemAddRequest();
        request.setProductId(10L);
        request.setQuantity(2);

        CartResponse response = cartService.addItem("cart-user@smartbuy.ai", request);

        assertNotNull(response);
        assertEquals(2, response.totalItems());
        assertEquals(new BigDecimal("1800.00"), response.subtotal()); // 2 * 900
        assertEquals(BigDecimal.ZERO, response.deliveryCharge()); // subtotal >= 500
        assertEquals(new BigDecimal("1800.00"), response.finalPayableAmount());
    }

    @Test
    @DisplayName("Add item with quantity exceeding available stock throws InsufficientStockException")
    void testAddItemInsufficientStockThrows() {
        when(userRepository.findByEmail("cart-user@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(cartRepository.findByUser(testUser)).thenReturn(Optional.of(testCart));
        when(productRepository.findByIdAndArchivedFalse(10L)).thenReturn(Optional.of(testProduct));
        when(cartItemRepository.findByCartAndProduct(testCart, testProduct)).thenReturn(Optional.empty());

        CartItemAddRequest request = new CartItemAddRequest();
        request.setProductId(10L);
        request.setQuantity(10); // only 5 available!

        assertThrows(InsufficientStockException.class, () -> cartService.addItem("cart-user@smartbuy.ai", request));
    }

    @Test
    @DisplayName("Apply valid coupon calculates percentage discount accurately")
    void testApplyCouponSuccess() {
        when(userRepository.findByEmail("cart-user@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(cartRepository.findByUser(testUser)).thenReturn(Optional.of(testCart));

        CartItem item = new CartItem(testCart, testProduct, 1);
        when(cartItemRepository.findByCartOrderByCreatedAtDesc(testCart)).thenReturn(List.of(item));

        Coupon coupon = new Coupon();
        coupon.setCode("SAVE10");
        coupon.setDiscountType(Coupon.DiscountType.PERCENTAGE);
        coupon.setDiscountValue(new BigDecimal("10.00")); // 10% off 900 = 90
        coupon.setMinOrderAmount(new BigDecimal("500.00"));
        coupon.setExpiryDate(Instant.now().plusSeconds(3600));
        coupon.setUsageLimit(100);
        coupon.setTimesUsed(0);
        coupon.setPerUserLimit(1);
        coupon.setActive(true);

        when(couponRepository.findByCodeIgnoreCaseAndActiveTrue("SAVE10")).thenReturn(Optional.of(coupon));
        when(redemptionRepository.countByCouponAndUser(coupon, testUser)).thenReturn(0L);

        ApplyCouponRequest request = new ApplyCouponRequest();
        request.setCouponCode("SAVE10");

        CartResponse response = cartService.applyCoupon("cart-user@smartbuy.ai", request);

        assertNotNull(response);
        assertEquals("SAVE10", response.couponCode());
        assertEquals(new BigDecimal("90.00"), response.couponDiscount());
        assertEquals(new BigDecimal("810.00"), response.finalPayableAmount());
    }
}
