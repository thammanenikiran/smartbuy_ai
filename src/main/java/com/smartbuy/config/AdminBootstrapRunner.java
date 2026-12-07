package com.smartbuy.config;

import com.smartbuy.entity.AuditLog;
import com.smartbuy.entity.User;
import com.smartbuy.enums.Role;
import com.smartbuy.repository.AuditLogRepository;
import com.smartbuy.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Component
public class AdminBootstrapRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.bootstrap.email:}")
    private String bootstrapEmail;

    @Value("${app.admin.bootstrap.password:}")
    private String bootstrapPassword;

    @Value("${app.admin.bootstrap.full-name:SmartBuy Administrator}")
    private String bootstrapFullName;

    @Value("${app.admin.bootstrap.phone:}")
    private String bootstrapPhone;

    public AdminBootstrapRunner(
            UserRepository userRepository,
            AuditLogRepository auditLogRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.auditLogRepository = auditLogRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (bootstrapEmail == null || bootstrapEmail.isBlank()
                || bootstrapPassword == null || bootstrapPassword.isBlank()) {
            return;
        }

        if (userRepository.countByRole(Role.ADMIN) > 0) {
            log.info("Administrator account already exists; skipping environment bootstrap.");
            return;
        }

        if (bootstrapPassword.length() < 8 || bootstrapPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            log.warn("ADMIN_BOOTSTRAP_PASSWORD does not meet length requirements (8-72 UTF-8 bytes); skipping bootstrap.");
            return;
        }

        String normalizedEmail = bootstrapEmail.trim().toLowerCase(Locale.ROOT);
        String phone = (bootstrapPhone != null && !bootstrapPhone.isBlank())
                ? bootstrapPhone.trim()
                : "9000000000";

        if (userRepository.existsByEmail(normalizedEmail) || userRepository.existsByPhoneNumber(phone)) {
            log.warn("Bootstrap admin email or phone is already registered; skipping bootstrap.");
            return;
        }

        User admin = new User();
        admin.setFullName(bootstrapFullName != null && !bootstrapFullName.isBlank()
                ? bootstrapFullName.trim()
                : "SmartBuy Administrator");
        admin.setEmail(normalizedEmail);
        admin.setPhoneNumber(phone);
        admin.setPassword(passwordEncoder.encode(bootstrapPassword));
        admin.setRole(Role.ADMIN);
        admin.setPhoneVerified(false);
        admin.setEmailVerified(false);
        admin.setActive(true);

        User saved = userRepository.save(admin);

        auditLogRepository.save(new AuditLog(
                "SYSTEM_BOOTSTRAP",
                "ADMIN_BOOTSTRAPPED",
                "User",
                String.valueOf(saved.getId()),
                "Initial administrator bootstrapped via environment configuration: " + normalizedEmail
        ));
        log.info("Bootstrapped initial administrator account: {}", normalizedEmail);
    }
}
