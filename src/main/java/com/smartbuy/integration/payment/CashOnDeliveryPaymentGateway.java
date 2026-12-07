package com.smartbuy.integration.payment;

import com.smartbuy.entity.Order;
import com.smartbuy.entity.Payment;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

@Component("codPaymentGateway")
public class CashOnDeliveryPaymentGateway implements PaymentGateway {

    @Override
    public PaymentResult initiatePayment(Order order) {
        String txId = "COD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return new PaymentResult(
                txId,
                order.getTotalAmount(),
                order.getCurrency(),
                false,
                null,
                "Cash on Delivery selected. Payment will be collected upon delivery."
        );
    }

    @Override
    public boolean verifySignature(String orderId, String paymentId, String signature) {
        // COD does not require online cryptographic signature verification
        return true;
    }

    @Override
    public RefundResult processRefund(Payment payment, BigDecimal amount, String reason) {
        String refundTx = "COD-REFUND-" + UUID.randomUUID().toString().substring(0, 8);
        return new RefundResult(true, refundTx, "Cash on delivery refund logged for manual bank transfer or payout.");
    }
}
