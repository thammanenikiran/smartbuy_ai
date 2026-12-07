package com.smartbuy.integration.payment;

import com.smartbuy.entity.Order;
import com.smartbuy.entity.Payment;

import java.math.BigDecimal;

public interface PaymentGateway {

    PaymentResult initiatePayment(Order order);

    boolean verifySignature(String orderId, String paymentId, String signature);

    RefundResult processRefund(Payment payment, BigDecimal amount, String reason);

    record PaymentResult(
            String transactionId,
            BigDecimal amount,
            String currency,
            boolean isOnline,
            String keyId,
            String message
    ) {
    }

    record RefundResult(
            boolean success,
            String refundTransactionId,
            String message
    ) {
    }
}
