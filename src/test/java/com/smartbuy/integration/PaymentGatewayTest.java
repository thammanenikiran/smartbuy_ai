package com.smartbuy.integration;

import com.smartbuy.entity.Order;
import com.smartbuy.entity.Payment;
import com.smartbuy.exception.PaymentException;
import com.smartbuy.integration.payment.CashOnDeliveryPaymentGateway;
import com.smartbuy.integration.payment.RazorpayPaymentGateway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class PaymentGatewayTest {

    @Test
    @DisplayName("Razorpay gateway refuses initiatePayment and processRefund even when keys are populated until live integration exists")
    void testRazorpayDisabledEvenWithKeys() {
        RazorpayPaymentGateway gateway = new RazorpayPaymentGateway();
        ReflectionTestUtils.setField(gateway, "keyId", "rzp_test_dummy");
        ReflectionTestUtils.setField(gateway, "keySecret", "secret_dummy");

        Order order = new Order();
        order.setTotalAmount(new BigDecimal("1000.00"));
        order.setCurrency("INR");

        Payment payment = new Payment();
        payment.setTransactionId("TXN-1");

        assertFalse(gateway.isOnlinePaymentsEnabled());
        assertThrows(PaymentException.class, () -> gateway.initiatePayment(order));
        assertThrows(PaymentException.class, () -> gateway.processRefund(payment, new BigDecimal("1000.00"), "Cancel"));
    }

    @Test
    @DisplayName("Cash on Delivery gateway initializes COD transaction successfully")
    void testCashOnDeliveryGateway() {
        CashOnDeliveryPaymentGateway cod = new CashOnDeliveryPaymentGateway();
        Order order = new Order();
        order.setTotalAmount(new BigDecimal("500.00"));
        order.setCurrency("INR");

        var result = cod.initiatePayment(order);
        assertFalse(result.isOnline());
        assertTrue(result.transactionId().startsWith("COD-"));
    }
}
