package com.smartbuy.integration;

import com.smartbuy.config.SecurityConfig;
import com.smartbuy.controller.order.OrderController;
import com.smartbuy.controller.payment.PaymentController;
import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.GlobalExceptionHandler;
import com.smartbuy.exception.PaymentException;
import com.smartbuy.integration.payment.CashOnDeliveryPaymentGateway;
import com.smartbuy.integration.payment.RazorpayPaymentGateway;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.security.*;
import com.smartbuy.service.OrderService;
import com.smartbuy.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {OrderController.class, PaymentController.class})
@Import({
        SecurityConfig.class,
        JwtService.class,
        CustomUserDetailsService.class,
        JwtAuthenticationFilter.class,
        JwtAuthenticationEntryPoint.class,
        JwtAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        RazorpayPaymentGateway.class,
        CashOnDeliveryPaymentGateway.class
})
@TestPropertySource(properties = {
        "app.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.jwt.expiration=3600000"
})
class PaymentAndOrderWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private OrderService orderService;

    @MockitoBean
    private PaymentService paymentService;

    private String customerJwt;

    @BeforeEach
    void setUp() {
        User customer = new User();
        ReflectionTestUtils.setField(customer, "id", 1L);
        customer.setEmail("buyer@smartbuy.ai");
        customer.setFullName("Buyer");
        customer.setRole(Role.CUSTOMER);
        customer.setActive(true);

        when(userRepository.findByEmail("buyer@smartbuy.ai")).thenReturn(Optional.of(customer));
        customerJwt = jwtService.generateToken(customer);
    }

    @Test
    @DisplayName("Online Razorpay checkout fails cleanly with PAYMENT_ERROR while Razorpay is disabled")
    void testOnlinePaymentCheckoutDisabled() throws Exception {
        when(orderService.checkout(eq("buyer@smartbuy.ai"), any()))
                .thenThrow(new PaymentException("Online payments via Razorpay are temporarily disabled"));

        mockMvc.perform(post("/api/orders/checkout")
                        .header("Authorization", "Bearer " + customerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deliveryAddressId\":1,\"paymentMethod\":\"ONLINE_RAZORPAY\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PAYMENT_ERROR"));
    }

    @Test
    @DisplayName("Webhook rejects requests when Razorpay integration is disabled")
    void testWebhookDisabledReturnsPaymentError() throws Exception {
        doThrow(new PaymentException("Payment webhook processing is disabled"))
                .when(paymentService).handleWebhook(any(), any());

        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":\"payment.captured\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PAYMENT_ERROR"));
    }
}
