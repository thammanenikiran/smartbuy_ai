package com.smartbuy.integration;

import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
class SecurityHardeningHeadersIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private String customerToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        User customer = userRepository.findByEmail("headers-cust@smartbuy.ai").orElseGet(() -> {
            User u = new User();
            u.setFullName("Headers Customer");
            u.setEmail("headers-cust@smartbuy.ai");
            u.setPhoneNumber("9811112222");
            u.setPassword(passwordEncoder.encode("StrongPass!123"));
            u.setRole(Role.CUSTOMER);
            u.setActive(true);
            return userRepository.save(u);
        });

        User admin = userRepository.findByEmail("headers-admin@smartbuy.ai").orElseGet(() -> {
            User u = new User();
            u.setFullName("Headers Admin");
            u.setEmail("headers-admin@smartbuy.ai");
            u.setPhoneNumber("9811113333");
            u.setPassword(passwordEncoder.encode("StrongPass!123"));
            u.setRole(Role.ADMIN);
            u.setActive(true);
            return userRepository.save(u);
        });

        customerToken = jwtService.generateToken(customer);
        adminToken = jwtService.generateToken(admin);
    }

    @Test
    @DisplayName("Correlation ID header is generated, propagated, and sanitized against injection")
    void correlationIdLifecycleAndSanitization() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-ID", not(emptyOrNullString())));

        mockMvc.perform(get("/api/v1/health")
                        .header("X-Correlation-ID", "trace-check_01.xyz"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-ID", "trace-check_01.xyz"));

        mockMvc.perform(get("/api/v1/health")
                        .header("X-Correlation-ID", "bad header!!<script>"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-ID", not("bad header!!<script>")))
                .andExpect(header().string("X-Correlation-ID", matchesPattern("^[a-zA-Z0-9._-]{8,64}$")));
    }

    @Test
    @DisplayName("Hardened HTTP security headers are present on API responses")
    void securityHeadersAreEnforced() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Permissions-Policy", containsString("camera=()")))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(header().doesNotExist("X-Powered-By"));
    }

    @Test
    @DisplayName("Actuator health is public while actuator metrics require ADMIN role")
    void actuatorRbacProtection() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.names").isArray());
    }
}
