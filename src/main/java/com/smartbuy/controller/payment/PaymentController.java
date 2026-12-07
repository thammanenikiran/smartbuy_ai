package com.smartbuy.controller.payment;

import com.smartbuy.dto.request.PaymentInitiateRequest;
import com.smartbuy.dto.request.PaymentVerificationRequest;
import com.smartbuy.dto.response.ApiResponse;
import com.smartbuy.dto.response.PaymentInitiateResponse;
import com.smartbuy.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payments")
@Tag(name = "Payments", description = "Payment Initiation, Signature Verification, and Webhook APIs")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/initiate")
    @Operation(summary = "Initiate payment for an order (COD or Online Gateway)")
    public ResponseEntity<ApiResponse<PaymentInitiateResponse>> initiatePayment(
            Authentication authentication,
            @Valid @RequestBody PaymentInitiateRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Payment initialized",
                paymentService.initiatePayment(authentication.getName(), request.getOrderId())
        ));
    }

    @PostMapping("/verify")
    @Operation(summary = "Cryptographically verify payment signature")
    public ResponseEntity<ApiResponse<Boolean>> verifyPayment(
            Authentication authentication,
            @Valid @RequestBody PaymentVerificationRequest request) {
        boolean verified = paymentService.verifyPayment(authentication.getName(), request);
        return ResponseEntity.ok(ApiResponse.ok("Payment signature verified successfully", verified));
    }

    @PostMapping("/webhook")
    @Operation(summary = "Payment gateway webhook handler (Public callback)")
    public ResponseEntity<ApiResponse<Void>> handleWebhook(
            @RequestBody String payload,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {
        paymentService.handleWebhook(payload, signature);
        return ResponseEntity.ok(ApiResponse.ok("Webhook processed", null));
    }
}
