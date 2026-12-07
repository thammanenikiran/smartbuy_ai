package com.smartbuy.integration.payment;

import com.smartbuy.entity.Order;
import com.smartbuy.entity.Payment;
import com.smartbuy.exception.PaymentException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Razorpay gateway adapter.
 * Online payments and automated online refunds are explicitly disabled until a genuine
 * server-to-server Razorpay REST API integration is implemented.
 */
@Component("razorpayPaymentGateway")
public class RazorpayPaymentGateway implements PaymentGateway {

    @Value("${app.payment.razorpay.key-id:}")
    private String keyId;

    @Value("${app.payment.razorpay.key-secret:}")
    private String keySecret;

    public boolean isOnlinePaymentsEnabled() {
        // Explicitly disabled until genuine Razorpay HTTP Orders/Refunds API integration is implemented
        return false;
    }

    @Override
    public PaymentResult initiatePayment(Order order) {
        throw new PaymentException(
                "Online payments via Razorpay are temporarily disabled because live Razorpay Orders API integration "
                        + "is not yet implemented. Please select Cash on Delivery (COD)."
        );
    }

    @Override
    public boolean verifySignature(String orderId, String paymentId, String signature) {
        if (!isOnlinePaymentsEnabled()
                || keySecret == null || keySecret.isBlank()
                || orderId == null || paymentId == null || signature == null) {
            return false;
        }

        try {
            String payload = orderId + "|" + paymentId;
            Mac sha256Hmac = Mac.getInstance("HmacSHA256");
            SecretKeySpec secretKey = new SecretKeySpec(keySecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            sha256Hmac.init(secretKey);
            byte[] hash = sha256Hmac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            byte[] expectedBytes = HexFormat.of().formatHex(hash).getBytes(StandardCharsets.UTF_8);
            byte[] actualBytes = signature.trim().toLowerCase().getBytes(StandardCharsets.UTF_8);

            return MessageDigest.isEqual(expectedBytes, actualBytes);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            return false;
        }
    }

    @Override
    public RefundResult processRefund(Payment payment, BigDecimal amount, String reason) {
        throw new PaymentException(
                "Automated online refunds via Razorpay are disabled until live Razorpay Refunds API integration "
                        + "is implemented. Please process manual refund reconciliation."
        );
    }
}
