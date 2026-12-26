package com.krikbuzz.contract;

import static org.assertj.core.api.Assertions.assertThat;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.auth.dto.AuthResponse;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "simulator.enabled=false")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ChatContractTest {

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
        registry.add("llm.api-key", () -> "");
    }

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate rest;

    @Autowired
    ObjectMapper objectMapper;

    String base() {
        return "http://localhost:" + port + "/api";
    }

    private HttpHeaders authHeaders(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            h.setBearerAuth(token);
        }
        return h;
    }

    @Test
    @Order(1)
    void chatPipelineAuthValidationModerationRateLimitAndWsBroadcast() throws Exception {
        // Public GET works
        ResponseEntity<String> initial = rest.getForEntity(base() + "/matches/demo/chat", String.class);
        assertThat(initial.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Unauthenticated POST -> 401
        ResponseEntity<String> unauth = rest.exchange(base() + "/matches/demo/chat", HttpMethod.POST,
                new HttpEntity<>(Map.of("text", "Hello"), authHeaders(null)), String.class);
        assertThat(unauth.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // Sign up chat user
        String token = rest.postForEntity(base() + "/auth/signup",
                Map.of("email", "chatter@test.local", "password", "Password1!", "name", "Chat Fan"),
                AuthResponse.class).getBody().token();

        // Connect WS client to observe chat broadcast
        BlockingQueue<JsonNode> wsChatEvents = new LinkedBlockingQueue<>();
        StandardWebSocketClient wsClient = new StandardWebSocketClient();
        WebSocketSession session = wsClient.execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession sess, TextMessage msg) throws Exception {
                JsonNode node = objectMapper.readTree(msg.getPayload());
                if ("chat".equals(node.path("type").asText())) {
                    wsChatEvents.add(node);
                }
            }
        }, URI.create("ws://localhost:" + port + "/ws?matchId=demo").toString()).get(5, TimeUnit.SECONDS);

        // Validation: blank and >200 chars -> 400 (does not consume rate limit)
        ResponseEntity<String> blank = rest.exchange(base() + "/matches/demo/chat", HttpMethod.POST,
                new HttpEntity<>(Map.of("text", "   "), authHeaders(token)), String.class);
        assertThat(blank.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        String tooLong = "a".repeat(201);
        ResponseEntity<String> longRes = rest.exchange(base() + "/matches/demo/chat", HttpMethod.POST,
                new HttpEntity<>(Map.of("text", tooLong), authHeaders(token)), String.class);
        assertThat(longRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Message 1 (clean) -> 200 + WS broadcast + real sender name
        ResponseEntity<String> ok1 = rest.exchange(base() + "/matches/demo/chat", HttpMethod.POST,
                new HttpEntity<>(Map.of("text", "Go Mavericks!"), authHeaders(token)), String.class);
        assertThat(ok1.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode ok1Json = objectMapper.readTree(ok1.getBody());
        assertThat(ok1Json.get("name").asText()).isEqualTo("Chat Fan");

        JsonNode wsEvent = wsChatEvents.poll(5, TimeUnit.SECONDS);
        assertThat(wsEvent).isNotNull();
        assertThat(wsEvent.get("message").get("text").asText()).isEqualTo("Go Mavericks!");
        assertThat(wsEvent.get("message").get("name").asText()).isEqualTo("Chat Fan");

        // Message 2 (abuse) -> 422, nothing saved, still counts toward 5/10s limit
        ResponseEntity<String> abuse = rest.exchange(base() + "/matches/demo/chat", HttpMethod.POST,
                new HttpEntity<>(Map.of("text", "you chutiya"), authHeaders(token)), String.class);
        assertThat(abuse.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);

        // Messages 3, 4, 5 (clean) -> 200
        for (int i = 3; i <= 5; i++) {
            ResponseEntity<String> ok = rest.exchange(base() + "/matches/demo/chat", HttpMethod.POST,
                    new HttpEntity<>(Map.of("text", "Msg " + i), authHeaders(token)), String.class);
            assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        }

        // Message 6 within 10s -> 429
        ResponseEntity<String> sixth = rest.exchange(base() + "/matches/demo/chat", HttpMethod.POST,
                new HttpEntity<>(Map.of("text", "Msg 6"), authHeaders(token)), String.class);
        assertThat(sixth.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        // Verify blocked message was NOT saved in GET /chat
        JsonNode history = objectMapper.readTree(rest.getForEntity(base() + "/matches/demo/chat", String.class).getBody())
                .get("messages");
        assertThat(history.size()).isEqualTo(4);
        for (JsonNode m : history) {
            assertThat(m.get("text").asText()).doesNotContain("chutiya");
        }

        session.close();
    }
}
