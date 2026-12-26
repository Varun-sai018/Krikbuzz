package com.krikbuzz.auth;

import com.krikbuzz.common.AppException;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class AdminSeeder implements CommandLineRunner {

    private final AuthService authService;

    @org.springframework.beans.factory.annotation.Value("${admin.email:}")
    private String adminEmail;

    @org.springframework.beans.factory.annotation.Value("${admin.password:}")
    private String adminPassword;

    public AdminSeeder(AuthService authService) {
        this.authService = authService;
    }

    @Override
    public void run(String... args) {
        if (adminEmail == null || adminEmail.isBlank() || adminPassword == null || adminPassword.isBlank()) {
            return;
        }
        try {
            authService.signup(adminEmail, adminPassword, "Admin", Role.ADMIN);
        } catch (AppException e) {
            // admin already exists
        }
    }
}
