package com.smartbuy.service;

import com.smartbuy.dto.request.PaymentVerificationRequest;
import com.smartbuy.dto.response.PaymentInitiateResponse;

public interface PaymentService {

    PaymentInitiateResponse initiatePayment(String userEmail, Long orderId);

    boolean verifyPayment(String userEmail, PaymentVerificationRequest request);

    void handleWebhook(String payload, String signature);
}
