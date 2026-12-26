package com.krikbuzz.auth;

import com.krikbuzz.auth.entity.Role;
import com.krikbuzz.auth.entity.User;
import com.krikbuzz.auth.repository.UserRepository;
import com.krikbuzz.auth.service.AuthService;
import com.krikbuzz.auth.service.JwtService;
import com.krikbuzz.common.exception.AppException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    UserRepository userRepository;

    @Mock
    JwtService jwtService;

    @InjectMocks
    AuthService authService;

    @Test
    void signupCreatesFan() {
        org.mockito.Mockito.when(userRepository.existsByEmail("a@b.c")).thenReturn(false);
        org.mockito.Mockito.when(userRepository.save(org.mockito.ArgumentMatchers.any(User.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        User user = authService.signup("a@b.c", "secret", "A");
        assertThat(user.getEmail()).isEqualTo("a@b.c");
        assertThat(user.getRole()).isEqualTo(Role.FAN);
        assertThat(user.getPasswordHash()).isNotEqualTo("secret");
        assertThat(authService.verifyPassword("secret", user.getPasswordHash())).isTrue();
    }

    @Test
    void signupNormalizesEmailToLowercase() {
        org.mockito.Mockito.when(userRepository.existsByEmail("a@b.c")).thenReturn(false);
        org.mockito.Mockito.when(userRepository.save(org.mockito.ArgumentMatchers.any(User.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        User user = authService.signup("A@B.C", "secret", "A");
        assertThat(user.getEmail()).isEqualTo("a@b.c");
    }

    @Test
    void signupRejectsDuplicateEmail() {
        org.mockito.Mockito.when(userRepository.existsByEmail("a@b.c")).thenReturn(true);
        assertThatThrownBy(() -> authService.signup("a@b.c", "secret", "A"))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getStatus()).isEqualTo(409));
    }

    @Test
    void authenticateSucceeds() {
        org.mockito.Mockito.when(userRepository.findByEmail("a@b.c"))
                .thenReturn(java.util.Optional.of(new User("a@b.c", authService.hashPassword("secret"), "A", Role.FAN)));
        User user = authService.authenticate("a@b.c", "secret");
        assertThat(user.getEmail()).isEqualTo("a@b.c");
    }

    @Test
    void authenticateRejectsBadPassword() {
        org.mockito.Mockito.when(userRepository.findByEmail("a@b.c"))
                .thenReturn(java.util.Optional.of(new User("a@b.c", authService.hashPassword("secret"), "A", Role.FAN)));
        assertThatThrownBy(() -> authService.authenticate("a@b.c", "wrong"))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getStatus()).isEqualTo(401));
    }
}
