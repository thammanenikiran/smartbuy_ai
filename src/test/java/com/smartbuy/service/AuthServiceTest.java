package com.smartbuy.service;

import com.smartbuy.dto.LoginRequest;
import com.smartbuy.dto.LoginResponse;
import com.smartbuy.dto.RegisterRequest;
import com.smartbuy.dto.RegisterResponse;
import com.smartbuy.dto.request.AdminCreateRequest;
import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.repository.AuditLogRepository;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.security.JwtService;
import com.smartbuy.security.LoginRateLimiter;
import com.smartbuy.security.RefreshTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private LoginRateLimiter loginRateLimiter;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
                userRepository,
                auditLogRepository,
                passwordEncoder,
                jwtService,
                refreshTokenService,
                loginRateLimiter
        );
    }

    @Test
    @DisplayName("Register customer successfully creates inactive account")
    void testRegisterSuccess() {
        RegisterRequest request = new RegisterRequest();
        request.setFullName("John Doe");
        request.setEmail("john@example.com");
        request.setPhoneNumber("9876543210");
        request.setPassword("StrongPass123");

        when(userRepository.existsByEmail("john@example.com")).thenReturn(false);
        when(userRepository.existsByPhoneNumber("9876543210")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass123")).thenReturn("encoded-pass");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(i -> {
            User u = i.getArgument(0);
            return u;
        });

        RegisterResponse response = authService.register(request);

        assertNotNull(response);
        assertFalse(response.phoneVerified());
        assertFalse(response.emailVerified());
        assertFalse(response.active());
        assertTrue(response.message().contains("Account activation required"));
    }

    @Test
    @DisplayName("Local dev profile auto-activates customer on registration without marking phone or email verified")
    void testRegisterAutoActivatesInDevWithoutFakingVerification() {
        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");
        AuthService devAuthService = new AuthService(
                userRepository, auditLogRepository, passwordEncoder, jwtService, refreshTokenService, loginRateLimiter,
                devEnv, true, false
        );

        RegisterRequest request = new RegisterRequest();
        request.setFullName("Dev User");
        request.setEmail("devuser@example.com");
        request.setPhoneNumber("9876543212");
        request.setPassword("StrongPass123");

        when(userRepository.existsByEmail("devuser@example.com")).thenReturn(false);
        when(userRepository.existsByPhoneNumber("9876543212")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass123")).thenReturn("encoded-pass");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(i -> i.getArgument(0));

        RegisterResponse response = devAuthService.register(request);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        User saved = userCaptor.getValue();

        assertEquals(Role.CUSTOMER, saved.getRole());
        assertTrue(saved.isActive());
        assertFalse(saved.isPhoneVerified());
        assertFalse(saved.isEmailVerified());
        assertTrue(response.active());
        assertFalse(response.phoneVerified());
        assertFalse(response.emailVerified());
    }

    @Test
    @DisplayName("Production profile NEVER bypasses verification even if auto-activate flag is misconfigured true")
    void testRegisterBlocksBypassInProdProfile() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        AuthService prodAuthService = new AuthService(
                userRepository, auditLogRepository, passwordEncoder, jwtService, refreshTokenService, loginRateLimiter,
                prodEnv, true, false
        );

        RegisterRequest request = new RegisterRequest();
        request.setFullName("Prod User");
        request.setEmail("produser@example.com");
        request.setPhoneNumber("9876543213");
        request.setPassword("StrongPass123");

        when(userRepository.existsByEmail("produser@example.com")).thenReturn(false);
        when(userRepository.existsByPhoneNumber("9876543213")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass123")).thenReturn("encoded-pass");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(i -> i.getArgument(0));

        RegisterResponse response = prodAuthService.register(request);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        User saved = userCaptor.getValue();

        assertEquals(Role.CUSTOMER, saved.getRole());
        assertFalse(saved.isActive());
        assertFalse(saved.isPhoneVerified());
        assertFalse(saved.isEmailVerified());
        assertFalse(response.active());
        assertFalse(response.phoneVerified());
        assertFalse(response.emailVerified());
    }

    @Test
    @DisplayName("Register with duplicate email throws DuplicateResourceException")
    void testRegisterDuplicateEmail() {
        RegisterRequest request = new RegisterRequest();
        request.setFullName("John Doe");
        request.setEmail("john@example.com");
        request.setPhoneNumber("9876543210");
        request.setPassword("StrongPass123");

        when(userRepository.existsByEmail("john@example.com")).thenReturn(true);

        assertThrows(DuplicateResourceException.class, () -> authService.register(request));
    }

    @Test
    @DisplayName("Login with inactive account throws Forbidden ResponseStatusException")
    void testLoginInactiveAccountThrowsForbidden() {
        LoginRequest request = new LoginRequest();
        request.setEmail("john@example.com");
        request.setPassword("StrongPass123");

        User inactiveUser = new User();
        inactiveUser.setEmail("john@example.com");
        inactiveUser.setPassword("encoded-pass");
        inactiveUser.setActive(false);

        when(userRepository.findByEmail("john@example.com")).thenReturn(Optional.of(inactiveUser));
        when(passwordEncoder.matches("StrongPass123", "encoded-pass")).thenReturn(true);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> authService.login(request));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Login with active account returns tokens and user info")
    void testLoginActiveAccountSuccess() {
        LoginRequest request = new LoginRequest();
        request.setEmail("john@example.com");
        request.setPassword("StrongPass123");

        User activeUser = new User();
        activeUser.setEmail("john@example.com");
        activeUser.setFullName("John Doe");
        activeUser.setRole(Role.CUSTOMER);
        activeUser.setPassword("encoded-pass");
        activeUser.setActive(true);

        when(userRepository.findByEmail("john@example.com")).thenReturn(Optional.of(activeUser));
        when(passwordEncoder.matches("StrongPass123", "encoded-pass")).thenReturn(true);
        when(jwtService.generateToken(activeUser)).thenReturn("jwt-access-token");
        when(jwtService.getExpiration()).thenReturn(3600000L);
        when(refreshTokenService.createRefreshToken(activeUser)).thenReturn("raw-refresh-token");

        LoginResponse response = authService.login(request);

        assertNotNull(response);
        assertEquals("jwt-access-token", response.token());
        assertEquals("raw-refresh-token", response.refreshToken());
        assertEquals("Bearer", response.tokenType());
        assertEquals("CUSTOMER", response.role());
    }

    @Test
    @DisplayName("Authenticated admin can create another admin without faking phone verification")
    void testCreateAdminByAdminSuccess() {
        AdminCreateRequest request = new AdminCreateRequest();
        request.setFullName("Second Admin");
        request.setEmail("admin2@smartbuy.ai");
        request.setPhoneNumber("9876543211");
        request.setPassword("StrongAdmin123!");

        when(userRepository.existsByEmail("admin2@smartbuy.ai")).thenReturn(false);
        when(userRepository.existsByPhoneNumber("9876543211")).thenReturn(false);
        when(passwordEncoder.encode("StrongAdmin123!")).thenReturn("encoded-admin-pass");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(i -> i.getArgument(0));

        RegisterResponse response = authService.createAdminByAdmin(request, "superadmin@smartbuy.ai");

        assertNotNull(response);
        assertFalse(response.phoneVerified());
        assertTrue(response.message().contains("Administrator created successfully"));
        verify(auditLogRepository).save(any());
    }
}
