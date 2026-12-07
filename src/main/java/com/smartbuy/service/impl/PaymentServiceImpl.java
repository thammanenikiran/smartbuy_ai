package com.smartbuy.service.impl;

import com.smartbuy.dto.request.PaymentVerificationRequest;
import com.smartbuy.dto.response.PaymentInitiateResponse;
import com.smartbuy.entity.Order;
import com.smartbuy.entity.OrderStatusHistory;
import com.smartbuy.entity.Payment;
import com.smartbuy.entity.User;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.exception.PaymentException;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.integration.payment.CashOnDeliveryPaymentGateway;
import com.smartbuy.integration.payment.PaymentGateway;
import com.smartbuy.integration.payment.RazorpayPaymentGateway;
import com.smartbuy.repository.OrderRepository;
import com.smartbuy.repository.PaymentRepository;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.service.PaymentService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class PaymentServiceImpl implements PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final CashOnDeliveryPaymentGateway codGateway;
    private final RazorpayPaymentGateway razorpayGateway;

    @Value("${app.payment.razorpay.webhook-secret:}")
    private String webhookSecret = "";

    public PaymentServiceImpl(
            PaymentRepository paymentRepository,
            OrderRepository orderRepository,
            UserRepository userRepository,
            CashOnDeliveryPaymentGateway codGateway,
            RazorpayPaymentGateway razorpayGateway) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.codGateway = codGateway;
        this.razorpayGateway = razorpayGateway;
    }

    private User getUserByEmail(String email) {
        return userRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
    }

    @Override
    @Transactional
    public PaymentInitiateResponse initiatePayment(String userEmail, Long orderId) {
        User user = getUserByEmail(userEmail);
        Order order = orderRepository.findByIdAndUser(orderId, user)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with ID: " + orderId));

        Payment payment = paymentRepository.findByOrder(order)
                .orElseGet(() -> {
                    Payment p = new Payment();
                    p.setOrder(order);
                    p.setPaymentMethod(order.getPaymentMethod());
                    p.setAmount(order.getTotalAmount());
                    p.setCurrency("INR");
                    return p;
                });

        if ("COD".equalsIgnoreCase(order.getPaymentMethod())) {
            var result = codGateway.initiatePayment(order);
            payment.setTransactionId(result.transactionId());
            payment.setStatus(Order.PaymentStatus.PENDING);
            paymentRepository.save(payment);

            return new PaymentInitiateResponse(
                    order.getId(),
                    order.getOrderNumber(),
                    result.transactionId(),
                    order.getTotalAmount(),
                    "INR",
                    "COD",
                    null,
                    false,
                    result.message()
            );
        } else {
            var result = razorpayGateway.initiatePayment(order);
            payment.setTransactionId(result.transactionId());
            payment.setStatus(Order.PaymentStatus.PENDING);
            paymentRepository.save(payment);

            return new PaymentInitiateResponse(
                    order.getId(),
                    order.getOrderNumber(),
                    result.transactionId(),
                    order.getTotalAmount(),
                    "INR",
                    "ONLINE_RAZORPAY",
                    result.keyId(),
                    true,
                    result.message()
            );
        }
    }

    @Override
    @Transactional
    public boolean verifyPayment(String userEmail, PaymentVerificationRequest request) {
        User user = getUserByEmail(userEmail);
        Order order = orderRepository.findByIdAndUser(request.getOrderId(), user)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with ID: " + request.getOrderId()));

        Payment payment = paymentRepository.findByOrder(order)
                .orElseThrow(() -> new ResourceNotFoundException("Payment record not found for order: " + order.getOrderNumber()));

        if (payment.getStatus() == Order.PaymentStatus.PAID) {
            return true;
        }

        boolean verified = razorpayGateway.verifySignature(
                request.getOrderTransactionId() != null ? request.getOrderTransactionId() : payment.getTransactionId(),
                request.getPaymentId(),
                request.getSignature()
        );

        if (verified) {
            payment.setStatus(Order.PaymentStatus.PAID);
            payment.setGatewaySignature(request.getSignature());
            paymentRepository.save(payment);

            order.setPaymentStatus(Order.PaymentStatus.PAID);
            if (order.getStatus() == Order.OrderStatus.PENDING_PAYMENT) {
                Order.OrderStatus from = order.getStatus();
                order.setStatus(Order.OrderStatus.CONFIRMED);
                order.getStatusHistory().add(new OrderStatusHistory(
                        order,
                        from,
                        Order.OrderStatus.CONFIRMED,
                        "Payment verified online (" + request.getPaymentId() + ")",
                        user.getEmail()
                ));
            }
            orderRepository.save(order);
            return true;
        } else {
            payment.setStatus(Order.PaymentStatus.FAILED);
            paymentRepository.save(payment);
            throw new InvalidOperationException("Payment verification signature failed. Transaction unverified.");
        }
    }

    @Override
    @Transactional
    public void handleWebhook(String payload, String signature) {
        if (!razorpayGateway.isOnlinePaymentsEnabled()) {
            throw new PaymentException("Payment webhook processing is disabled until genuine Razorpay integration is enabled.");
        }
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new PaymentException("Payment webhook processing is not configured (RAZORPAY_WEBHOOK_SECRET is missing).");
        }
        if (signature == null || signature.isBlank()) {
            throw new PaymentException("Missing X-Razorpay-Signature webhook header.");
        }
        try {
            Mac sha256Hmac = Mac.getInstance("HmacSHA256");
            SecretKeySpec secretKey = new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            sha256Hmac.init(secretKey);
            byte[] hash = sha256Hmac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            byte[] expectedBytes = HexFormat.of().formatHex(hash).getBytes(StandardCharsets.UTF_8);
            byte[] actualBytes = signature.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
                throw new PaymentException("Invalid webhook signature.");
            }
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new PaymentException("Failed to verify webhook signature: " + ex.getMessage());
        }
    }
}
