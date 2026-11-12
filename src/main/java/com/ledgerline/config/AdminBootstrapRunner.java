package com.ledgerline.config;

import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.enums.UserStatus;
import com.ledgerline.users.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${ledgerline.bootstrap.admin-email:admin@ledgerline.com}")
    private String adminEmail;

    @Value("${ledgerline.bootstrap.admin-password:}")
    private String adminPassword;

    @Value("${ledgerline.bootstrap.admin-name:System Administrator}")
    private String adminName;

    public AdminBootstrapRunner(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (userRepository.existsByRole(UserRole.ROLE_ADMIN)) {
            log.info("Administrator account already exists. Bootstrap skipped.");
            return;
        }

        if (adminPassword == null || adminPassword.trim().isEmpty()) {
            log.warn("INITIAL_ADMIN_PASSWORD is not configured. Admin bootstrap skipped.");
            return;
        }

        User admin = new User(
            UUID.randomUUID(),
            adminEmail,
            passwordEncoder.encode(adminPassword.trim()),
            adminName,
            UserRole.ROLE_ADMIN,
            UserStatus.ACTIVE
        );

        userRepository.save(admin);
        log.info("First administrator account bootstrapped successfully for: {}", adminEmail);
    }
}

