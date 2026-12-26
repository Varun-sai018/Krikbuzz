package com.krikbuzz.contract;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.ClassOrderer;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestClassOrder;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import com.krikbuzz.auth.dto.AuthResponse;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "simulator.enabled=false")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthContractTest {

    record Credentials(String email, String password, String name) {
    }

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("krikbuzz")
            .withUsername("postgres")
            .withPassword("postgres");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("jwt.secret", () -> "test-secret-that-is-long-enough-for-hs256-signing");
        registry.add("admin.email", () -> "admin@test.local");
        registry.add("admin.password", () -> "admin-secret");
    }

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate rest;

    String base() {
        return "http://localhost:" + port + "/api";
    }

    @Test
    @Order(1)
    void healthReturnsOk() {
        ResponseEntity<String> res = rest.getForEntity(base() + "/health", String.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).contains("\"status\":\"ok\"");
    }

    @Test
    @Order(2)
    void signupCreatesFanAndReturnsToken() {
        Credentials creds = new Credentials("eve@test.local", "Password1!", "Eve");
        ResponseEntity<AuthResponse> res = rest.postForEntity(base() + "/auth/signup", creds, AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().token()).isNotBlank();
        assertThat(res.getBody().user().id()).isNotNull();
        assertThat(res.getBody().user().email()).isEqualTo("eve@test.local");
        assertThat(res.getBody().user().role()).isEqualTo("FAN");
    }

    @Test
    @Order(3)
    void signupDuplicateEmailReturns409() {
        Credentials creds = new Credentials("eve@test.local", "Password1!", "Eve");
        ResponseEntity<AuthResponse> res = rest.postForEntity(base() + "/auth/signup", creds, AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    @Order(4)
    void loginReturnsToken() {
        Credentials creds = new Credentials("eve@test.local", "Password1!", "Eve");
        ResponseEntity<AuthResponse> res = rest.postForEntity(base() + "/auth/login", creds, AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody().token()).isNotBlank();
    }

    @Test
    @Order(5)
    void loginWrongPasswordReturns401() {
        Credentials creds = new Credentials("eve@test.local", "wrong", "Eve");
        ResponseEntity<AuthResponse> res = rest.postForEntity(base() + "/auth/login", creds, AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @Order(6)
    void protectedEndpointRequiresAuth() {
        // POST /api/matches/{id}/simulate is admin-only; without a token it must be 401
        HttpHeaders headers = new HttpHeaders();
        HttpEntity<Void> entity = new HttpEntity<>(headers);
        ResponseEntity<String> res = rest.exchange(base() + "/matches/demo/simulate",
                HttpMethod.POST, entity, String.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @Order(7)
    void seededAdminLogsInWithAdminRole() {
        Credentials creds = new Credentials("admin@test.local", "admin-secret", "Admin");
        ResponseEntity<AuthResponse> res = rest.postForEntity(base() + "/auth/login", creds, AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().user().role()).isEqualTo("ADMIN");
    }

    @Test
    @Order(8)
    void signupIgnoresSuppliedAdminRole() {
        var payload = java.util.Map.of(
                "email", "spoof@test.local",
                "password", "Password1!",
                "name", "Spoof",
                "role", "ADMIN");
        ResponseEntity<AuthResponse> res = rest.postForEntity(base() + "/auth/signup", payload, AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().user().role()).isEqualTo("FAN");
    }

    @Test
    @Order(9)
    void jwtForDeletedOrMissingUserReturns401OnProtectedEndpoint(
            @Autowired com.krikbuzz.auth.service.JwtService jwtService) {
        com.krikbuzz.auth.entity.User ghost = new com.krikbuzz.auth.entity.User(
                "ghost@test.local", "hash", "Ghost", com.krikbuzz.auth.entity.Role.FAN);
        ghost.setId(999999L);
        String ghostToken = jwtService.generateToken(ghost);
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(ghostToken);
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        ResponseEntity<String> res = rest.exchange(
                base() + "/matches/demo/predictions",
                HttpMethod.POST,
                new HttpEntity<>(java.util.Map.of("innings", 1, "over", 2, "bucket", "0-5"), headers),
                String.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

}
