package com.krikbuzz.auth.service;

import com.krikbuzz.auth.dto.AuthResponse;
import com.krikbuzz.auth.entity.Role;
import com.krikbuzz.auth.entity.User;
import com.krikbuzz.auth.repository.UserRepository;
import com.krikbuzz.common.config.AppProperties.AuthProperties;
import com.krikbuzz.common.exception.AppException;
import com.krikbuzz.common.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Handles user registration, password verification, and JWT session creation. */
@Service
public class AuthService {

    private static final int DEFAULT_BCRYPT_STRENGTH = 10;

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final BCryptPasswordEncoder passwordEncoder;

    @Autowired
    public AuthService(UserRepository userRepository, JwtService jwtService, AuthProperties authProperties) {
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        int strength = authProperties != null && authProperties.bcryptStrength() >= 4
                ? authProperties.bcryptStrength()
                : DEFAULT_BCRYPT_STRENGTH;
        this.passwordEncoder = new BCryptPasswordEncoder(strength);
    }

    AuthService(UserRepository userRepository, JwtService jwtService) {
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        this.passwordEncoder = new BCryptPasswordEncoder(DEFAULT_BCRYPT_STRENGTH);
    }

    public String hashPassword(String password) {
        return passwordEncoder.encode(password);
    }

    public boolean verifyPassword(String plain, String hash) {
        return passwordEncoder.matches(plain, hash);
    }

    @Transactional
    public User signup(String email, String password, String name) {
        return signup(email, password, name, Role.FAN);
    }

    @Transactional
    public User signup(String email, String password, String name, Role role) {
        String normalizedEmail = email.trim().toLowerCase();
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new AppException(409, ErrorCode.DUPLICATE_EMAIL, "Email already registered");
        }
        String normalizedName = name == null ? "" : name.trim();
        User user = new User(normalizedEmail, hashPassword(password), normalizedName, role);
        return userRepository.save(user);
    }

    @Transactional
    public AuthResponse signupFan(String email, String password, String name) {
        User user = signup(email, password, name, Role.FAN);
        return toAuthResponse(user);
    }

    public User authenticate(String email, String password) {
        String normalizedEmail = email.trim().toLowerCase();
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new AppException(401, ErrorCode.INVALID_CREDENTIALS, "Invalid email or password"));
        if (!verifyPassword(password, user.getPasswordHash())) {
            throw new AppException(401, ErrorCode.INVALID_CREDENTIALS, "Invalid email or password");
        }
        return user;
    }

    public AuthResponse login(String email, String password) {
        User user = authenticate(email, password);
        return toAuthResponse(user);
    }

    private AuthResponse toAuthResponse(User user) {
        String token = jwtService.generateToken(user);
        return new AuthResponse(
                token,
                new AuthResponse.UserDto(user.getId(), user.getEmail(), user.getName(), user.getRole().name()));
    }
}
