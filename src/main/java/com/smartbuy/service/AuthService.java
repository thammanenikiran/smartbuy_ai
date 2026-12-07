package com.smartbuy.service;

import com.smartbuy.dto.*;
import com.smartbuy.dto.request.AdminCreateRequest;
import com.smartbuy.entity.AuditLog;
import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import com.smartbuy.exception.DuplicateResourceException;
import com.smartbuy.exception.InvalidOperationException;
import com.smartbuy.exception.ResourceNotFoundException;
import com.smartbuy.repository.AuditLogRepository;
import com.smartbuy.repository.UserRepository;
import com.smartbuy.security.JwtService;
import com.smartbuy.security.LoginRateLimiter;
import com.smartbuy.security.RefreshTokenService;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final LoginRateLimiter loginRateLimiter;
    private final Environment environment;
    private final boolean autoActivateOnRegister;
    private final boolean otpEnabled;

    @Autowired(required = false)
    private MeterRegistry meterRegistry;

    public AuthService(
            UserRepository userRepository,
            AuditLogRepository auditLogRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RefreshTokenService refreshTokenService,
            LoginRateLimiter loginRateLimiter) {
        this(userRepository, auditLogRepository, passwordEncoder, jwtService, refreshTokenService, loginRateLimiter, null, false, false);
    }

    @Autowired
    public AuthService(
            UserRepository userRepository,
            AuditLogRepository auditLogRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RefreshTokenService refreshTokenService,
            LoginRateLimiter loginRateLimiter,
            Environment environment,
            @Value("${app.auth.auto-activate-on-register:false}") boolean autoActivateOnRegister,
            @Value("${app.otp.enabled:false}") boolean otpEnabled) {
        this.userRepository = userRepository;
        this.auditLogRepository = auditLogRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.loginRateLimiter = loginRateLimiter;
        this.environment = environment;
        this.autoActivateOnRegister = autoActivateOnRegister;
        this.otpEnabled = otpEnabled;
    }

    /**
     * Direct auto-activation on customer registration is permitted ONLY when:
     * - OTP enforcement is disabled,
     * - app.auth.auto-activate-on-register is explicitly true, AND
     * - Spring is running in dev without prod active (fail-closed in production).
     */
    private boolean isLocalDevDirectActivationAllowed() {
        if (!autoActivateOnRegister || otpEnabled) {
            return false;
        }
        if (environment == null) {
            return true;
        }
        return environment.acceptsProfiles(Profiles.of("dev"))
                && !environment.acceptsProfiles(Profiles.of("prod"));
    }

    private void recordRegistrationFailure(String reason) {
        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.auth.registration.failure", "reason", reason).increment();
        }
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        String phoneNumber = request.getPhoneNumber().trim();

        if (request.getPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            recordRegistrationFailure("invalid_password_length");
            log.warn("Customer registration rejected: password exceeds byte limit");
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password must not exceed 72 UTF-8 bytes"
            );
        }

        if (userRepository.existsByEmail(email)) {
            recordRegistrationFailure("duplicate_email");
            log.warn("Customer registration rejected: duplicate email");
            throw new DuplicateResourceException("Registration details already in use");
        }

        if (userRepository.existsByPhoneNumber(phoneNumber)) {
            recordRegistrationFailure("duplicate_phone");
            log.warn("Customer registration rejected: duplicate phone");
            throw new DuplicateResourceException("Registration details already in use");
        }

        boolean activateImmediately = isLocalDevDirectActivationAllowed();

        User user = new User();
        user.setFullName(request.getFullName().trim());
        user.setEmail(email);
        user.setPhoneNumber(phoneNumber);
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setRole(Role.CUSTOMER);
        user.setPhoneVerified(false);
        user.setEmailVerified(false);
        user.setActive(activateImmediately);

        try {
            User savedUser = userRepository.saveAndFlush(user);
            if (meterRegistry != null) {
                meterRegistry.counter("smartbuy.auth.registration.success").increment();
            }
            log.info("Customer registered [userId={}, active={}]", savedUser.getId(), activateImmediately);
            String message = activateImmediately
                    ? "Registration successful. You can now sign in."
                    : "Registration successful. Account activation required.";
            return new RegisterResponse(
                    savedUser.getId(),
                    message,
                    false,
                    false,
                    activateImmediately
            );
        } catch (DataIntegrityViolationException ex) {
            recordRegistrationFailure("data_integrity");
            log.warn("Customer registration failed due to data integrity constraint");
            throw new DuplicateResourceException("Registration details could not be saved");
        }
    }

    @Transactional
    public LoginResponse login(LoginRequest request) {
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);

        try {
            loginRateLimiter.checkRateLimit(email);
        } catch (RuntimeException ex) {
            if (meterRegistry != null) {
                meterRegistry.counter("smartbuy.auth.login.failure").increment();
            }
            log.warn("Login blocked by rate limiter");
            throw ex;
        }

        User user = userRepository.findByEmail(email)
                .orElse(null);

        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            loginRateLimiter.recordFailedAttempt(email);
            if (meterRegistry != null) {
                meterRegistry.counter("smartbuy.auth.login.failure").increment();
            }
            log.warn("Login authentication failed [userFound={}]", user != null);
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid email or password"
            );
        }

        if (!user.isActive()) {
            if (meterRegistry != null) {
                meterRegistry.counter("smartbuy.auth.login.failure").increment();
            }
            log.warn("Login rejected for inactive account [userId={}]", user.getId());
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Account is not activated"
            );
        }

        loginRateLimiter.recordSuccess(email);
        if (meterRegistry != null) {
            meterRegistry.counter("smartbuy.auth.login.success").increment();
        }
        log.info("User authenticated [userId={}, role={}]", user.getId(), user.getRole());

        String accessToken = jwtService.generateToken(user);
        String refreshToken = refreshTokenService.createRefreshToken(user);

        return new LoginResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getRole().name(),
                accessToken,
                "Bearer",
                jwtService.getExpiration() / 1000,
                refreshToken
        );
    }

    @Transactional
    public LoginResponse refresh(RefreshTokenRequest request) {
        RefreshTokenService.RefreshTokenResult result =
                refreshTokenService.rotateRefreshToken(request.getRefreshToken());

        User user = result.user();
        if (!user.isActive()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account is deactivated");
        }

        String newAccessToken = jwtService.generateToken(user);

        return new LoginResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getRole().name(),
                newAccessToken,
                "Bearer",
                jwtService.getExpiration() / 1000,
                result.newRawRefreshToken()
        );
    }

    @Transactional
    public void logout(RefreshTokenRequest request) {
        if (request != null && request.getRefreshToken() != null) {
            refreshTokenService.revokeRefreshToken(request.getRefreshToken());
        }
    }

    @Transactional
    public void changePassword(String email, ChangePasswordRequest request) {
        User user = userRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            throw new InvalidOperationException("Current password does not match");
        }

        if (request.getNewPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new InvalidOperationException("Password must not exceed 72 UTF-8 bytes");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);

        // Revoke all refresh tokens on password change for security
        refreshTokenService.revokeAllUserTokens(user);
    }

    @Transactional
    public RegisterResponse createAdminByAdmin(AdminCreateRequest request, String actorEmail) {
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        String phoneNumber = request.getPhoneNumber().trim();

        if (request.getPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new InvalidOperationException("Password must not exceed 72 UTF-8 bytes");
        }

        if (userRepository.existsByEmail(email) || userRepository.existsByPhoneNumber(phoneNumber)) {
            throw new DuplicateResourceException("Administrator email or phone number already in use");
        }

        User user = new User();
        user.setFullName(request.getFullName().trim());
        user.setEmail(email);
        user.setPhoneNumber(phoneNumber);
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setRole(Role.ADMIN);
        user.setPhoneVerified(false);
        user.setEmailVerified(false);
        user.setActive(true);

        User savedUser = userRepository.saveAndFlush(user);

        auditLogRepository.save(new AuditLog(
                actorEmail,
                "ADMIN_CREATED",
                "User",
                String.valueOf(savedUser.getId()),
                "Provisioned administrator account: " + email
        ));

        return new RegisterResponse(savedUser.getId(), "Administrator created successfully", false, false, true);
    }
}
