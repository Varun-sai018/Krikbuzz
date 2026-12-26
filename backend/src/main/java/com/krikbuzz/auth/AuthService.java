package com.krikbuzz.auth;

import com.krikbuzz.common.AppException;
import com.krikbuzz.common.ErrorCode;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(10);

    public AuthService(UserRepository userRepository) {
        this.userRepository = userRepository;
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
        User user = new User(normalizedEmail, hashPassword(password), name, role);
        return userRepository.save(user);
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

    public User findById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new AppException(404, ErrorCode.NOT_FOUND, "User not found"));
    }
}
