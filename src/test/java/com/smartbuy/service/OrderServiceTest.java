package com.smartbuy.service;

import com.smartbuy.dto.request.CheckoutRequest;
import com.smartbuy.dto.response.OrderResponse;
import com.smartbuy.entity.*;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.repository.*;
import com.smartbuy.service.impl.OrderServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private CartRepository cartRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AddressRepository addressRepository;

    @Mock
    private CouponRepository couponRepository;

    @Mock
    private CouponRedemptionRepository redemptionRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private RefundRepository refundRepository;

    @Mock
    private ReturnRequestRepository returnRequestRepository;

    @Mock
    private InventoryMovementRepository inventoryMovementRepository;

    @Mock
    private UserInteractionRepository interactionRepository;

    private OrderStateValidator orderStateValidator;
    private OrderService orderService;
    private User testUser;
    private Address testAddress;
    private Cart testCart;
    private Product testProduct;

    @BeforeEach
    void setUp() {
        orderStateValidator = new OrderStateValidator();
        orderService = new OrderServiceImpl(
                orderRepository,
                cartRepository,
                cartItemRepository,
                productRepository,
                userRepository,
                addressRepository,
                couponRepository,
                redemptionRepository,
                paymentRepository,
                refundRepository,
                returnRequestRepository,
                inventoryMovementRepository,
                interactionRepository,
                orderStateValidator
        );

        testUser = new User();
        testUser.setEmail("order-customer@smartbuy.ai");
        testUser.setFullName("Order Tester");
        testUser.setActive(true);

        testAddress = new Address();
        testAddress.setRecipientName("Order Tester");
        testAddress.setPhoneNumber("9876543210");
        testAddress.setAddressLine1("123 MG Road");
        testAddress.setCity("Bengaluru");
        testAddress.setState("Karnataka");
        testAddress.setPostalCode("560001");
        testAddress.setCountry("India");

        testCart = new Cart(testUser);

        testProduct = new Product();
        testProduct.setId(50L);
        testProduct.setSku("PRD-50");
        testProduct.setName("Gaming Keyboard");
        testProduct.setPrice(new BigDecimal("2500.00"));
        testProduct.setDiscountPercentage(BigDecimal.ZERO);
        testProduct.setStockQuantity(10);
        testProduct.setReservedStock(0);
        testProduct.setActive(true);
        testProduct.setArchived(false);
    }

    @Test
    @DisplayName("Checkout successfully creates order, reserves inventory, and clears cart")
    void testCheckoutSuccess() {
        when(userRepository.findByEmail("order-customer@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(addressRepository.findByIdAndUser(1L, testUser)).thenReturn(Optional.of(testAddress));
        when(cartRepository.findByUser(testUser)).thenReturn(Optional.of(testCart));

        CartItem item = new CartItem(testCart, testProduct, 2);
        when(cartItemRepository.findByCartOrderByCreatedAtDesc(testCart)).thenReturn(List.of(item));
        when(productRepository.findByIdWithLock(50L)).thenReturn(Optional.of(testProduct));
        when(orderRepository.save(any(Order.class))).thenAnswer(i -> {
            Order o = i.getArgument(0);
            return o;
        });

        CheckoutRequest request = new CheckoutRequest();
        request.setDeliveryAddressId(1L);
        request.setPaymentMethod("COD");

        OrderResponse response = orderService.checkout("order-customer@smartbuy.ai", request);

        assertNotNull(response);
        assertEquals("CONFIRMED", response.status());
        assertEquals("COD", response.paymentMethod());
        assertEquals(new BigDecimal("5000.00"), response.totalAmount());
        assertEquals(2, testProduct.getReservedStock(), "Stock must be reserved for order");
        verify(cartItemRepository).deleteAll(any());
    }

    @Test
    @DisplayName("Invalid state transition throws InvalidOperationException")
    void testInvalidStateTransition() {
        assertThrows(InvalidOperationException.class, () ->
                orderStateValidator.validateTransition(Order.OrderStatus.CANCELLED, Order.OrderStatus.DELIVERED)
        );
    }

    @Test
    @DisplayName("Order cancellation releases reserved inventory")
    void testCancelOrderReleasesInventory() {
        Order order = new Order();
        order.setStatus(Order.OrderStatus.CONFIRMED);
        order.setUser(testUser);
        order.setPaymentMethod("COD");
        order.setTotalAmount(new BigDecimal("2500.00"));

        testProduct.setReservedStock(2);
        OrderItem item = new OrderItem(order, testProduct, "PRD-50", "Keyboard", new BigDecimal("2500.00"), BigDecimal.ZERO, new BigDecimal("2500.00"), 2, new BigDecimal("5000.00"));
        order.getItems().add(item);

        when(userRepository.findByEmail("order-customer@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(orderRepository.findByIdAndUser(100L, testUser)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenReturn(order);

        OrderResponse response = orderService.cancelOrder("order-customer@smartbuy.ai", 100L, "Changed mind");

        assertNotNull(response);
        assertEquals("CANCELLED", response.status());
        assertEquals(0, testProduct.getReservedStock(), "Reserved stock should be released");
    }

    @Test
    @DisplayName("Checkout rejects unsupported payment method")
    void testCheckoutInvalidPaymentMethodThrows() {
        when(userRepository.findByEmail("order-customer@smartbuy.ai")).thenReturn(Optional.of(testUser));

        CheckoutRequest request = new CheckoutRequest();
        request.setDeliveryAddressId(1L);
        request.setPaymentMethod("UNKNOWN_WALLET");

        assertThrows(InvalidOperationException.class,
                () -> orderService.checkout("order-customer@smartbuy.ai", request));
    }

    @Test
    @DisplayName("Checkout rejects idempotency key belonging to another user")
    void testCheckoutIdempotencyCrossUserRejected() {
        User otherUser = new User();
        otherUser.setEmail("other@smartbuy.ai");

        // Use reflection to give distinct IDs
        org.springframework.test.util.ReflectionTestUtils.setField(testUser, "id", 1L);
        org.springframework.test.util.ReflectionTestUtils.setField(otherUser, "id", 2L);

        Order otherOrder = new Order();
        otherOrder.setUser(otherUser);
        otherOrder.setOrderNumber("ORD-OTHER");

        when(userRepository.findByEmail("order-customer@smartbuy.ai")).thenReturn(Optional.of(testUser));
        when(orderRepository.findByIdempotencyKey("dup-key-1")).thenReturn(Optional.of(otherOrder));

        CheckoutRequest request = new CheckoutRequest();
        request.setDeliveryAddressId(1L);
        request.setPaymentMethod("COD");
        request.setIdempotencyKey("dup-key-1");

        assertThrows(DuplicateResourceException.class,
                () -> orderService.checkout("order-customer@smartbuy.ai", request));
    }
}
