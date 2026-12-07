package com.smartbuy.security;

import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import com.smartbuy.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
class SecurityDevProfileIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Test
    @DisplayName("Dev registration auto-activates CUSTOMER without marking phoneVerified or emailVerified true and permits direct login")
    void testDevRegistrationAllowsImmediateLoginWithoutFakingVerification() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Dev Direct Tester\",\"email\":\"devdirect@smartbuy.ai\",\"phoneNumber\":\"9876543210\",\"password\":\"StrongPass123!\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.phoneVerified").value(false))
                .andExpect(jsonPath("$.emailVerified").value(false));

        User saved = userRepository.findByEmail("devdirect@smartbuy.ai").orElseThrow();
        assertEquals(Role.CUSTOMER, saved.getRole());
        assertTrue(saved.isActive());
        assertFalse(saved.isPhoneVerified());
        assertFalse(saved.isEmailVerified());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"devdirect@smartbuy.ai\",\"password\":\"StrongPass123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    @DisplayName("Legacy dev activation endpoint is disabled and pending accounts can be enabled by Admin without faking verification")
    void testLegacyDevActivationDisabledAndAdminPendingActivationPreservesFlags() throws Exception {
        mockMvc.perform(post("/api/auth/dev/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"devdirect@smartbuy.ai\",\"activationKey\":\"any-key\"}"))
                .andExpect(status().isUnauthorized());

        User pending = userRepository.findByEmail("pending-cust@smartbuy.ai").orElseGet(() -> {
            User u = new User();
            u.setFullName("Pending Customer");
            u.setEmail("pending-cust@smartbuy.ai");
            u.setPhoneNumber("9876543299");
            u.setPassword(passwordEncoder.encode("StrongPass123!"));
            u.setRole(Role.CUSTOMER);
            u.setActive(false);
            u.setPhoneVerified(false);
            u.setEmailVerified(false);
            return userRepository.save(u);
        });
        assertFalse(pending.isActive());

        User admin = userRepository.findByEmail("bootstrap-admin@smartbuy.ai").orElseThrow();
        String adminJwt = jwtService.generateToken(admin);

        mockMvc.perform(post("/api/admin/customers/activate-pending")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.activatedCount").value(1));

        User reloaded = userRepository.findByEmail("pending-cust@smartbuy.ai").orElseThrow();
        assertTrue(reloaded.isActive());
        assertFalse(reloaded.isPhoneVerified());
        assertFalse(reloaded.isEmailVerified());
    }
}
