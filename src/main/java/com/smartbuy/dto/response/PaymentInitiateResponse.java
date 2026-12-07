package com.smartbuy.dto.response;

import java.math.BigDecimal;

public record PaymentInitiateResponse(
        Long orderId,
        String orderNumber,
        String transactionId,
        BigDecimal amount,
        String currency,
        String paymentMethod,
        String keyId,
        boolean onlinePaymentEnabled,
        String message
) {
}
