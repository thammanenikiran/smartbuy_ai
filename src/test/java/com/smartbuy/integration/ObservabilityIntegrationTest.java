package com.smartbuy.integration;

import com.smartbuy.dto.RegisterRequest;
import com.smartbuy.dto.request.CheckoutRequest;
import com.smartbuy.dto.request.ShipmentStatusUpdateRequest;
import com.smartbuy.dto.request.StockUpdateRequest;
import com.smartbuy.entity.*;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.security.JwtService;
import com.smartbuy.service.AuthService;
import com.smartbuy.service.DeliveryService;
import com.smartbuy.service.OrderService;
import com.smartbuy.service.ProductService;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability
@ActiveProfiles({"dev", "test"})
@TestPropertySource(properties = {
        "app.monitoring.prometheus-scrape-token=test-scrape-token-secret-12345"
})
class ObservabilityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private AuthService authService;

    @Autowired
    private ProductService productService;

    @Autowired
    private OrderService orderService;

    private String customerToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        User customer = userRepository.findByEmail("obs-cust@smartbuy.ai").orElseGet(() -> {
            User u = new User();
            u.setFullName("Obs Customer");
            u.setEmail("obs-cust@smartbuy.ai");
            u.setPhoneNumber("9822221111");
            u.setPassword(passwordEncoder.encode("StrongPass!123"));
            u.setRole(Role.CUSTOMER);
            u.setActive(true);
            return userRepository.save(u);
        });

        User admin = userRepository.findByEmail("obs-admin@smartbuy.ai").orElseGet(() -> {
            User u = new User();
            u.setFullName("Obs Admin");
            u.setEmail("obs-admin@smartbuy.ai");
            u.setPhoneNumber("9822223333");
            u.setPassword(passwordEncoder.encode("StrongPass!123"));
            u.setRole(Role.ADMIN);
            u.setActive(true);
            return userRepository.save(u);
        });

        customerToken = jwtService.generateToken(customer);
        adminToken = jwtService.generateToken(admin);
    }

    @Test
    @DisplayName("Health readiness and liveness probes respond UP without exposing details anonymously")
    void healthProbesRespondCleanly() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("Prometheus endpoint enforces ADMIN or dedicated scraper token and scraper token cannot access admin APIs")
    void prometheusEndpointSecurity() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer wrong-token"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer test-scrape-token-secret-12345"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("jvm_memory_used_bytes")));

        // Dedicated scrape token must NOT grant access to admin business endpoints or /actuator/metrics
        mockMvc.perform(get("/api/admin/dashboard")
                        .header("Authorization", "Bearer test-scrape-token-secret-12345"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("hikaricp_connections")))
                .andExpect(content().string(containsString("smartbuy_db_connectivity_up{application=\"smartbuy-backend\"} 1.0")));
    }

    @Test
    @Transactional
    @DisplayName("Business metrics record registrations, catalog, recommendations timing, inventory & order failures without PII")
    void businessMetricsRecordCorrectlyWithoutPii() throws Exception {
        double beforeRegOk = meterRegistry.counter("smartbuy.auth.registration.success").count();
        RegisterRequest reg = new RegisterRequest();
        reg.setFullName("Metric Tester");
        reg.setEmail("metric-reg@smartbuy.ai");
        reg.setPhoneNumber("9833334444");
        reg.setPassword("StrongPass!123");
        authService.register(reg);
        assertEquals(beforeRegOk + 1.0, meterRegistry.counter("smartbuy.auth.registration.success").count());

        assertThrows(DuplicateResourceException.class, () -> authService.register(reg));
        assertTrue(meterRegistry.counter("smartbuy.auth.registration.failure", "reason", "duplicate_email").count() >= 1.0);

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk());
        assertTrue(meterRegistry.counter("smartbuy.catalog.requests", "endpoint", "list").count() >= 1.0);

        mockMvc.perform(get("/api/recommendations/trending"))
                .andExpect(status().isOk());
        assertTrue(meterRegistry.timer("smartbuy.recommendations.duration", "endpoint", "trending").count() >= 1L);

        StockUpdateRequest badStock = new StockUpdateRequest();
        badStock.setQuantityChange(-100);
        badStock.setReason("Audit check");
        assertThrows(Exception.class, () -> productService.updateStock(999999L, badStock, "obs-admin@smartbuy.ai"));
        assertTrue(meterRegistry.counter("smartbuy.inventory.update.failure", "reason", "product_not_found").count() >= 1.0);

        CheckoutRequest invalidCheckout = new CheckoutRequest();
        invalidCheckout.setPaymentMethod("ONLINE_RAZORPAY");
        invalidCheckout.setDeliveryAddressId(1L);
        assertThrows(Exception.class, () -> orderService.checkout("obs-cust@smartbuy.ai", invalidCheckout));
        assertTrue(meterRegistry.counter("smartbuy.orders.failed", "reason", "payment_method_disabled").count() >= 1.0);

        // Verify Prometheus scrape output contains no test customer email strings in metric labels
        String promBody = mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer test-scrape-token-secret-12345"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertFalse(promBody.contains("metric-reg@smartbuy.ai"));
        assertFalse(promBody.contains("obs-cust@smartbuy.ai"));
    }
}
