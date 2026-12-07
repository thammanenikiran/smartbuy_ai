package com.smartbuy.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartbuy.config.SecurityConfig;
import com.smartbuy.controller.AuthController;
import com.smartbuy.controller.admin.AdminUserController;
import com.smartbuy.controller.analytics.AdminAnalyticsController;
import com.smartbuy.controller.customer.CustomerController;
import com.smartbuy.dto.RegisterResponse;
import com.smartbuy.dto.request.AdminCreateRequest;
import com.smartbuy.dto.response.DashboardSummaryResponse;
import com.smartbuy.dto.response.UserProfileResponse;
import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.GlobalExceptionHandler;
import com.smartbuy.recommendation.service.RecommendationService;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.service.AdminAnalyticsService;
import com.smartbuy.service.AuthService;
import com.smartbuy.service.CustomerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        AuthController.class,
        AdminUserController.class,
        AdminAnalyticsController.class,
        CustomerController.class
})
@Import({
        SecurityConfig.class,
        JwtService.class,
        CustomUserDetailsService.class,
        JwtAuthenticationFilter.class,
        JwtAuthenticationEntryPoint.class,
        JwtAccessDeniedHandler.class,
        GlobalExceptionHandler.class
})
@ActiveProfiles("prod")
@TestPropertySource(properties = {
        "app.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.jwt.expiration=3600000"
})
class SecurityProdProfileIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private AdminAnalyticsService analyticsService;

    @MockitoBean
    private RecommendationService recommendationService;

    @MockitoBean
    private CustomerService customerService;

    private User customerUser;
    private User adminUser;
    private String customerJwt;
    private String adminJwt;

    @BeforeEach
    void setUp() {
        customerUser = new User();
        ReflectionTestUtils.setField(customerUser, "id", 1L);
        customerUser.setEmail("cust@smartbuy.ai");
        customerUser.setFullName("Customer User");
        customerUser.setRole(Role.CUSTOMER);
        customerUser.setActive(true);

        adminUser = new User();
        ReflectionTestUtils.setField(adminUser, "id", 2L);
        adminUser.setEmail("admin@smartbuy.ai");
        adminUser.setFullName("Admin User");
        adminUser.setRole(Role.ADMIN);
        adminUser.setActive(true);

        when(userRepository.findByEmail("cust@smartbuy.ai")).thenReturn(Optional.of(customerUser));
        when(userRepository.findByEmail("admin@smartbuy.ai")).thenReturn(Optional.of(adminUser));

        customerJwt = jwtService.generateToken(customerUser);
        adminJwt = jwtService.generateToken(adminUser);
    }

    @Test
    @DisplayName("Dev activation endpoint is blocked in prod profile (unauthenticated and authenticated)")
    void testDevActivationBlockedInProd() throws Exception {
        mockMvc.perform(post("/api/auth/dev/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"cust@smartbuy.ai\",\"activationKey\":\"any\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/dev/activate")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"cust@smartbuy.ai\",\"activationKey\":\"any\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Swagger UI and OpenAPI docs are blocked in prod profile")
    void testSwaggerBlockedInProd() throws Exception {
        mockMvc.perform(get("/swagger-ui.html"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/v3/api-docs")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Legacy public admin provisioning endpoint is removed and returns 401")
    void testPublicAdminProvisionRemoved() throws Exception {
        mockMvc.perform(post("/api/auth/admin/provision")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Admin analytics dashboard enforces ROLE_ADMIN")
    void testAdminAuthorizationOnDashboard() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/dashboard")
                        .header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        when(analyticsService.getDashboardSummary()).thenReturn(
                new DashboardSummaryResponse(BigDecimal.ZERO, 0, 1, 0, 0, 0, 0));

        mockMvc.perform(get("/api/admin/dashboard")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @DisplayName("Controlled admin creation requires ROLE_ADMIN JWT")
    void testControlledAdminCreationRequiresAdminRole() throws Exception {
        AdminCreateRequest req = new AdminCreateRequest();
        req.setFullName("New Admin");
        req.setEmail("newadmin@smartbuy.ai");
        req.setPhoneNumber("9876543219");
        req.setPassword("StrongPass123!");

        mockMvc.perform(post("/api/admin/users/admin")
                        .header("Authorization", "Bearer " + customerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());

        when(authService.createAdminByAdmin(any(AdminCreateRequest.class), eq("admin@smartbuy.ai")))
                .thenReturn(new RegisterResponse(10L, "Administrator created successfully", false));

        mockMvc.perform(post("/api/admin/users/admin")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.phoneVerified").value(false))
                .andExpect(jsonPath("$.data.emailVerified").value(false));
    }

    @Test
    @DisplayName("Customer profile rejects missing or tampered JWT and accepts valid customer JWT")
    void testCustomerProfileJwtValidation() throws Exception {
        mockMvc.perform(get("/api/customers/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/customers/me")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());

        when(customerService.getUserProfile("cust@smartbuy.ai"))
                .thenReturn(new UserProfileResponse(1L, "Customer User", "cust@smartbuy.ai",
                        "9876543210", "CUSTOMER", false, true, LocalDateTime.now()));

        mockMvc.perform(get("/api/customers/me")
                        .header("Authorization", "Bearer " + customerJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("cust@smartbuy.ai"))
                .andExpect(jsonPath("$.data.emailVerified").value(false));
    }
}
