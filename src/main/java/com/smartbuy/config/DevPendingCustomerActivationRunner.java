package com.smartbuy.config;

import com.smartbuy.enums.Role;
import com.smartbuy.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Local-development-only runner that activates previously registered pending CUSTOMER accounts
 * when OTP verification is disabled in dev. Never active in prod, never deletes records, and
 * never marks phoneVerified or emailVerified as true.
 */
@Component
@Profile("dev")
@ConditionalOnProperty(name = "app.dev.activate-pending-customers", havingValue = "true")
public class DevPendingCustomerActivationRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevPendingCustomerActivationRunner.class);

    private final UserRepository userRepository;
    private final Environment environment;

    public DevPendingCustomerActivationRunner(UserRepository userRepository, Environment environment) {
        this.userRepository = userRepository;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            log.warn("Refusing to auto-activate pending customer accounts when prod profile is active.");
            return;
        }
        int activated = userRepository.activatePendingByRole(Role.CUSTOMER);
        if (activated > 0) {
            log.info("Local dev mode activated {} pending customer account(s) (verification flags preserved as false).", activated);
        }
    }
}
