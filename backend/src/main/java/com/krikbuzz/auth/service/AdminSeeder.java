package com.krikbuzz.auth.service;

import com.krikbuzz.auth.entity.Role;
import com.krikbuzz.common.config.AppProperties.AdminProperties;
import com.krikbuzz.common.exception.AppException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/** Seeds the configured admin account at startup when credentials are provided via environment variables. */
@Component
public class AdminSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminSeeder.class);

    private final AuthService authService;
    private final AdminProperties adminProperties;

    public AdminSeeder(AuthService authService, AdminProperties adminProperties) {
        this.authService = authService;
        this.adminProperties = adminProperties;
    }

    @Override
    public void run(String... args) {
        String adminEmail = adminProperties.email();
        String adminPassword = adminProperties.password();
        if (adminEmail == null || adminEmail.isBlank() || adminPassword == null || adminPassword.isBlank()) {
            log.info("Admin credentials not configured; skipping startup admin seeding");
            return;
        }
        try {
            authService.signup(adminEmail, adminPassword, "Admin", Role.ADMIN);
            log.info("Seeded admin account");
        } catch (AppException e) {
            log.debug("Admin account already present");
        }
    }
}
