package com.smartbuy.service.impl;

import com.smartbuy.dto.request.CheckoutRequest;
import com.smartbuy.dto.request.OrderStatusUpdateRequest;
import com.smartbuy.dto.request.ReturnCreateRequest;
import com.smartbuy.dto.response.OrderResponse;
import com.smartbuy.entity.*;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.InsufficientStockException;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.exception.PaymentException;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.recommendation.service.InteractionTrackingService;
import com.smartbuy.repository.*;
import com.smartbuy.service.OrderService;
import com.smartbuy.service.OrderStateValidator;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class OrderServiceImpl implements OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderServiceImpl.class);

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final AddressRepository addressRepository;
    private final CouponRepository couponRepository;
    private final CouponRedemptionRepository redemptionRepository;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final ReturnRequestRepository returnRequestRepository;
    private final InventoryMovementRepository inventoryMovementRepository;
    private final UserInteractionRepository interactionRepository;
    private final OrderStateValidator orderStateValidator;

    @Autowired(required = false)
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    private InteractionTrackingService interactionTrackingService;

    @Value("${app.order.free-delivery-threshold:500.00}")
    private BigDecimal freeDeliveryThreshold = new BigDecimal("500.00");

    @Value("${app.order.default-delivery-charge:50.00}")
    private BigDecimal defaultDeliveryCharge = new BigDecimal("50.00");

    @Value("${app.order.tax-rate:0.00}")
    private BigDecimal taxRate = BigDecimal.ZERO;

    public OrderServiceImpl(
            OrderRepository orderRepository,
            CartRepository cartRepository,
            CartItemRepository cartItemRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            AddressRepository addressRepository,
            CouponRepository couponRepository,
            CouponRedemptionRepository redemptionRepository,
            PaymentRepository paymentRepository,
            RefundRepository refundRepository,
            ReturnRequestRepository returnRequestRepository,
            InventoryMovementRepository inventoryMovementRepository,
            UserInteractionRepository interactionRepository,
            OrderStateValidator orderStateValidator) {
        this.orderRepository = orderRepository;
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.addressRepository = addressRepository;
        this.couponRepository = couponRepository;
        this.redemptionRepository = redemptionRepository;
        this.paymentRepository = paymentRepository;
        this.refundRepository = refundRepository;
        this.returnRequestRepository = returnRequestRepository;
        this.inventoryMovementRepository = inventoryMovementRepository;
        this.interactionRepository = interactionRepository;
        this.orderStateValidator = orderStateValidator;
    }

    private User getUserByEmail(String email) {
        return userRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
    }

    private void recordOrderFailure(String reason, Long userId) {
        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.orders.failed", "reason", reason).increment();
        }
        log.warn("Order placement failed [reason={}, userId={}]", reason, userId);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"trendingProducts", "similarProducts"}, allEntries = true)
    public OrderResponse checkout(String userEmail, CheckoutRequest request) {
        User user = getUserByEmail(userEmail);

        // Idempotency check: if client sent an idempotency key and order already exists for this user, return it!
        if (request.getIdempotencyKey() != null && !request.getIdempotencyKey().isBlank()) {
            var existing = orderRepository.findByIdempotencyKey(request.getIdempotencyKey().trim());
            if (existing.isPresent()) {
                if (!existing.get().getUser().getId().equals(user.getId())) {
                    recordOrderFailure("duplicate_idempotency", user.getId());
                    throw new DuplicateResourceException("Idempotency key already in use");
                }
                return OrderResponse.fromEntity(existing.get());
            }
        }

        // Validate and normalize payment method
        String rawMethod = request.getPaymentMethod().trim().toUpperCase(Locale.ROOT);
        String normalizedPaymentMethod;
        if ("COD".equals(rawMethod) || "CASH_ON_DELIVERY".equals(rawMethod)) {
            normalizedPaymentMethod = "COD";
        } else if ("ONLINE_RAZORPAY".equals(rawMethod) || "RAZORPAY".equals(rawMethod)) {
            recordOrderFailure("payment_method_disabled", user.getId());
            throw new PaymentException(
                    "Online payments via Razorpay are temporarily disabled until live Razorpay API integration is implemented. "
                            + "Please use Cash on Delivery (COD)."
            );
        } else {
            recordOrderFailure("unsupported_payment_method", user.getId());
            throw new InvalidOperationException("Unsupported payment method: " + request.getPaymentMethod()
                    + ". Supported values: COD");
        }

        Address address = addressRepository.findByIdAndUser(request.getDeliveryAddressId(), user)
                .orElseThrow(() -> {
                    recordOrderFailure("address_not_found", user.getId());
                    return new ResourceNotFoundException("Delivery address not found or does not belong to you");
                });

        String addressSnapshot = String.format(
                "Recipient: %s | Phone: %s | Address: %s%s, %s, %s - %s, %s",
                address.getRecipientName(),
                address.getPhoneNumber(),
                address.getAddressLine1(),
                (address.getAddressLine2() != null ? " " + address.getAddressLine2() : ""),
                address.getCity(),
                address.getState(),
                address.getPostalCode(),
                address.getCountry()
        );

        Cart cart = cartRepository.findByUser(user)
                .orElseThrow(() -> {
                    recordOrderFailure("empty_cart", user.getId());
                    return new InvalidOperationException("Shopping cart is empty");
                });

        List<CartItem> cartItems = cartItemRepository.findByCartOrderByCreatedAtDesc(cart);
        if (cartItems.isEmpty()) {
            recordOrderFailure("empty_cart", user.getId());
            throw new InvalidOperationException("Cannot checkout with an empty cart");
        }

        // Lock and validate stock for all items before making any modifications (prevents concurrent overselling)
        java.util.Map<Long, Product> lockedProducts = new java.util.HashMap<>();
        for (CartItem item : cartItems) {
            Product p = productRepository.findByIdWithLock(item.getProduct().getId())
                    .orElseThrow(() -> {
                        recordOrderFailure("product_not_found", user.getId());
                        return new ResourceNotFoundException("Product not found: " + item.getProduct().getId());
                    });

            if (!p.isActive() || p.isArchived()) {
                recordOrderFailure("inactive_product", user.getId());
                throw new InvalidOperationException("Product is no longer available: " + p.getName());
            }

            if (p.getAvailableStock() < item.getQuantity()) {
                recordOrderFailure("insufficient_stock", user.getId());
                throw new InsufficientStockException("Insufficient stock for product " + p.getName()
                        + ". Available: " + p.getAvailableStock() + ", in cart: " + item.getQuantity());
            }
            lockedProducts.put(p.getId(), p);
        }

        // Create Order
        String orderNumber = "ORD-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        Order order = new Order();
        order.setOrderNumber(orderNumber);
        order.setUser(user);
        order.setDeliveryAddressSnapshot(addressSnapshot);
        order.setPaymentMethod(normalizedPaymentMethod);
        order.setNotes(request.getNotes());
        order.setIdempotencyKey(request.getIdempotencyKey() != null ? request.getIdempotencyKey().trim() : null);

        boolean isCod = "COD".equals(normalizedPaymentMethod);
        order.setStatus(isCod ? Order.OrderStatus.CONFIRMED : Order.OrderStatus.PENDING_PAYMENT);
        order.setPaymentStatus(Order.PaymentStatus.PENDING);

        BigDecimal subtotal = BigDecimal.ZERO;

        for (CartItem item : cartItems) {
            Product p = lockedProducts.get(item.getProduct().getId());

            // Reserve stock atomically
            p.setReservedStock(p.getReservedStock() + item.getQuantity());
            productRepository.save(p);

            inventoryMovementRepository.save(new InventoryMovement(
                    p,
                    -item.getQuantity(),
                    InventoryMovement.MovementType.ORDER_RESERVATION,
                    orderNumber,
                    "Reserved for order " + orderNumber,
                    user.getEmail()
            ));

            BigDecimal effective = p.getEffectivePrice();
            BigDecimal discountOnUnit = p.getPrice().subtract(effective);
            BigDecimal itemTotal = effective.multiply(BigDecimal.valueOf(item.getQuantity()));
            subtotal = subtotal.add(itemTotal);

            OrderItem orderItem = new OrderItem(
                    order,
                    p,
                    p.getSku(),
                    p.getName(),
                    p.getPrice(),
                    discountOnUnit.multiply(BigDecimal.valueOf(item.getQuantity())),
                    effective,
                    item.getQuantity(),
                    itemTotal
            );
            order.getItems().add(orderItem);

            // Record PURCHASE behavior interaction for AI Recommendation engine + conversion attribution
            interactionRepository.save(new UserInteraction(
                    user,
                    p,
                    UserInteraction.InteractionType.PURCHASE,
                    "Order " + orderNumber
            ));
            if (interactionTrackingService != null) {
                interactionTrackingService.recordPurchaseAttribution(user, p);
            }
        }

        subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);
        order.setSubtotal(subtotal);

        // Apply coupon discount if attached to cart and eligible
        BigDecimal couponDiscount = BigDecimal.ZERO;
        CouponRedemption pendingRedemption = null;
        if (cart.getAppliedCoupon() != null) {
            Coupon coupon = cart.getAppliedCoupon();
            long userRedemptions = redemptionRepository.countByCouponAndUser(coupon, user);
            if (coupon.isActive()
                    && coupon.getExpiryDate().isAfter(Instant.now())
                    && coupon.getTimesUsed() < coupon.getUsageLimit()
                    && userRedemptions < coupon.getPerUserLimit()
                    && (coupon.getMinOrderAmount() == null || subtotal.compareTo(coupon.getMinOrderAmount()) >= 0)) {

                if (coupon.getDiscountType() == Coupon.DiscountType.PERCENTAGE) {
                    BigDecimal calc = subtotal.multiply(coupon.getDiscountValue().divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP));
                    if (coupon.getMaxDiscountAmount() != null && calc.compareTo(coupon.getMaxDiscountAmount()) > 0) {
                        calc = coupon.getMaxDiscountAmount();
                    }
                    couponDiscount = calc.setScale(2, RoundingMode.HALF_UP);
                } else {
                    couponDiscount = coupon.getDiscountValue().min(subtotal).setScale(2, RoundingMode.HALF_UP);
                }

                coupon.setTimesUsed(coupon.getTimesUsed() + 1);
                couponRepository.save(coupon);

                pendingRedemption = new CouponRedemption(coupon, user, null, couponDiscount);
            }
        }
        order.setDiscountAmount(couponDiscount);

        BigDecimal deliveryCharge = BigDecimal.ZERO;
        if (subtotal.compareTo(freeDeliveryThreshold) < 0) {
            deliveryCharge = defaultDeliveryCharge;
        }
        order.setDeliveryCharge(deliveryCharge);

        BigDecimal taxableAmount = subtotal.subtract(couponDiscount).max(BigDecimal.ZERO);
        BigDecimal taxAmount = taxableAmount.multiply(taxRate).setScale(2, RoundingMode.HALF_UP);
        order.setTaxAmount(taxAmount);

        BigDecimal totalAmount = taxableAmount.add(deliveryCharge).add(taxAmount).setScale(2, RoundingMode.HALF_UP);
        order.setTotalAmount(totalAmount);

        // Initial order status history
        order.getStatusHistory().add(new OrderStatusHistory(
                order,
                null,
                order.getStatus(),
                "Order placed successfully (" + order.getPaymentMethod() + ")",
                user.getEmail()
        ));

        Order savedOrder = orderRepository.save(order);

        if (pendingRedemption != null) {
            pendingRedemption.setOrderId(savedOrder.getId());
            redemptionRepository.save(pendingRedemption);
        }

        // Initialize Payment record
        Payment payment = new Payment();
        payment.setOrder(savedOrder);
        payment.setPaymentMethod(savedOrder.getPaymentMethod());
        payment.setAmount(savedOrder.getTotalAmount());
        payment.setCurrency("INR");
        payment.setStatus(Order.PaymentStatus.PENDING);
        payment.setTransactionId(isCod ? "COD-" + savedOrder.getId() : "TXN-" + savedOrder.getOrderNumber());
        paymentRepository.save(payment);

        // Clear cart
        cartItemRepository.deleteAll(cart.getItems());
        cart.getItems().clear();
        cart.setAppliedCoupon(null);
        cartRepository.save(cart);

        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.orders.placed").increment();
        }
        log.info("Order placed successfully [orderId={}, paymentMethod={}, itemCount={}]",
                savedOrder.getId(), savedOrder.getPaymentMethod(), savedOrder.getItems().size());

        return OrderResponse.fromEntity(savedOrder);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse getOrderById(String userEmail, Long orderId) {
        User user = getUserByEmail(userEmail);
        Order order;
        if (user.getRole() == Role.ADMIN) {
            order = orderRepository.findById(orderId)
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found with ID: " + orderId));
        } else {
            order = orderRepository.findByIdAndUser(orderId, user)
                    .orElseThrow(() -> new ResourceNotFoundException("Order not found or does not belong to you"));
        }
        return OrderResponse.fromEntity(order);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderResponse> getUserOrders(String userEmail, Pageable pageable) {
        User user = getUserByEmail(userEmail);
        return orderRepository.findByUserOrderByCreatedAtDesc(user, pageable)
                .map(OrderResponse::fromEntity);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"trendingProducts", "similarProducts"}, allEntries = true)
    public OrderResponse cancelOrder(String userEmail, Long orderId, String reason) {
        User user = getUserByEmail(userEmail);
        Order order = orderRepository.findByIdAndUser(orderId, user)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found or does not belong to you"));

        orderStateValidator.validateTransition(order.getStatus(), Order.OrderStatus.CANCELLED);

        // Release reserved inventory
        for (OrderItem item : order.getItems()) {
            Product p = item.getProduct();
            if (p != null) {
                p.setReservedStock(Math.max(0, p.getReservedStock() - item.getQuantity()));
                productRepository.save(p);

                inventoryMovementRepository.save(new InventoryMovement(
                        p,
                        item.getQuantity(),
                        InventoryMovement.MovementType.ORDER_RELEASE,
                        order.getOrderNumber(),
                        "Order cancelled: " + reason,
                        user.getEmail()
                ));
            }
        }

        Order.OrderStatus from = order.getStatus();
        order.setStatus(Order.OrderStatus.CANCELLED);

        // If paid, create refund entry
        paymentRepository.findByOrder(order).ifPresent(payment -> {
            if (payment.getStatus() == Order.PaymentStatus.PAID) {
                payment.setStatus(Order.PaymentStatus.REFUND_PENDING);
                paymentRepository.save(payment);
                refundRepository.save(new Refund(order, payment, order.getTotalAmount(), "Order cancellation refund"));
            } else {
                payment.setStatus(Order.PaymentStatus.CANCELLED);
                paymentRepository.save(payment);
            }
        });

        order.getStatusHistory().add(new OrderStatusHistory(
                order,
                from,
                Order.OrderStatus.CANCELLED,
                "Cancelled by customer: " + reason,
                user.getEmail()
        ));

        return OrderResponse.fromEntity(orderRepository.save(order));
    }

    @Override
    @Transactional
    public OrderResponse requestReturn(String userEmail, Long orderId, ReturnCreateRequest request) {
        User user = getUserByEmail(userEmail);
        Order order = orderRepository.findByIdAndUser(orderId, user)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found or does not belong to you"));

        if (order.getStatus() != Order.OrderStatus.DELIVERED) {
            throw new InvalidOperationException("Returns are only eligible for delivered orders");
        }

        orderStateValidator.validateTransition(order.getStatus(), Order.OrderStatus.RETURN_REQUESTED);

        Order.OrderStatus from = order.getStatus();
        order.setStatus(Order.OrderStatus.RETURN_REQUESTED);

        returnRequestRepository.save(new ReturnRequest(order, user, request.getReason()));

        order.getStatusHistory().add(new OrderStatusHistory(
                order,
                from,
                Order.OrderStatus.RETURN_REQUESTED,
                "Return requested: " + request.getReason(),
                user.getEmail()
        ));

        return OrderResponse.fromEntity(orderRepository.save(order));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderResponse> getAllOrders(Pageable pageable) {
        return orderRepository.findAll(pageable)
                .map(OrderResponse::fromEntity);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"trendingProducts", "similarProducts"}, allEntries = true)
    public OrderResponse updateOrderStatus(Long orderId, OrderStatusUpdateRequest request, String adminEmail) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with ID: " + orderId));

        Order.OrderStatus from = order.getStatus();
        Order.OrderStatus to = request.getStatus();

        orderStateValidator.validateTransition(from, to);

        // Inventory fulfillment: When shipped, reduce physical stock and release reservation
        if (to == Order.OrderStatus.SHIPPED && from != Order.OrderStatus.SHIPPED) {
            for (OrderItem item : order.getItems()) {
                Product p = item.getProduct();
                if (p != null) {
                    p.setStockQuantity(Math.max(0, p.getStockQuantity() - item.getQuantity()));
                    p.setReservedStock(Math.max(0, p.getReservedStock() - item.getQuantity()));
                    productRepository.save(p);

                    inventoryMovementRepository.save(new InventoryMovement(
                            p,
                            -item.getQuantity(),
                            InventoryMovement.MovementType.ORDER_FULFILLMENT,
                            order.getOrderNumber(),
                            "Fulfilled order " + order.getOrderNumber(),
                            adminEmail
                    ));
                }
            }
        }

        // If DELIVERED and was COD, mark payment as PAID
        if (to == Order.OrderStatus.DELIVERED && "COD".equalsIgnoreCase(order.getPaymentMethod())) {
            order.setPaymentStatus(Order.PaymentStatus.PAID);
            paymentRepository.findByOrder(order).ifPresent(p -> {
                p.setStatus(Order.PaymentStatus.PAID);
                paymentRepository.save(p);
            });
        }

        order.setStatus(to);
        order.getStatusHistory().add(new OrderStatusHistory(
                order,
                from,
                to,
                request.getComment() != null ? request.getComment() : "Status updated by admin",
                adminEmail
        ));

        return OrderResponse.fromEntity(orderRepository.save(order));
    }
}
