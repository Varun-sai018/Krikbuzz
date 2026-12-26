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
class CommentaryAndAskContractTest {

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
        if (token != null) h.setBearerAuth(token);
        return h;
    }

    @Test
    @Order(1)
    void commentaryPersistsAndBroadcastsAndAskAnswersFromDb() throws Exception {
        String adminToken = rest.postForEntity(base() + "/auth/login",
                Map.of("email", "admin@test.local", "password", "admin-secret"),
                AuthResponse.class).getBody().token();
        String fanToken = rest.postForEntity(base() + "/auth/signup",
                Map.of("email", "asker@test.local", "password", "Password1!", "name", "Asker"),
                AuthResponse.class).getBody().token();

        // Connect WS client to observe async commentary frame
        BlockingQueue<JsonNode> wsCommentary = new LinkedBlockingQueue<>();
        WebSocketSession session = new StandardWebSocketClient().execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession sess, TextMessage msg) throws Exception {
                JsonNode node = objectMapper.readTree(msg.getPayload());
                if ("commentary".equals(node.path("type").asText())) {
                    wsCommentary.add(node);
                }
            }
        }, URI.create("ws://localhost:" + port + "/ws?matchId=demo").toString()).get(5, TimeUnit.SECONDS);

        // Simulate 6 balls
        rest.exchange(base() + "/matches/demo/simulate", HttpMethod.POST,
                new HttpEntity<>(Map.of("balls", 6), authHeaders(adminToken)), String.class);

        JsonNode firstComm = wsCommentary.poll(5, TimeUnit.SECONDS);
        assertThat(firstComm).isNotNull();
        assertThat(firstComm.get("text").asText()).isNotBlank();
        assertThat(firstComm.get("source").asText()).isEqualTo("template");

        // Wait briefly for async commentary persistence on all 6 balls
        Thread.sleep(300);
        JsonNode balls = objectMapper.readTree(
                rest.getForEntity(base() + "/matches/demo/balls?since=0", String.class).getBody()
        ).get("balls");
        assertThat(balls.size()).isEqualTo(6);
        assertThat(balls.get(0).get("commentary").asText()).isNotBlank();
        session.close();

        // Unauthenticated Ask -> 401
        ResponseEntity<String> unauth = rest.exchange(base() + "/matches/demo/ask", HttpMethod.POST,
                new HttpEntity<>(Map.of("question", "What is the score?"), authHeaders(null)), String.class);
        assertThat(unauth.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // Blank question -> 400
        ResponseEntity<String> blank = rest.exchange(base() + "/matches/demo/ask", HttpMethod.POST,
                new HttpEntity<>(Map.of("question", "  "), authHeaders(fanToken)), String.class);
        assertThat(blank.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Score question -> 200 matching DB runs
        JsonNode match = objectMapper.readTree(rest.getForEntity(base() + "/matches/demo", String.class).getBody());
        String expectedRuns = match.get("score").get("runs").asText();
        ResponseEntity<String> scoreRes = rest.exchange(base() + "/matches/demo/ask", HttpMethod.POST,
                new HttpEntity<>(Map.of("question", "What is the current score?"), authHeaders(fanToken)), String.class);
        assertThat(scoreRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(scoreRes.getBody()).get("answer").asText()).contains(expectedRuns);

        // Unsupported question -> exact refusal
        ResponseEntity<String> unsup = rest.exchange(base() + "/matches/demo/ask", HttpMethod.POST,
                new HttpEntity<>(Map.of("question", "Who will win the World Cup?"), authHeaders(fanToken)), String.class);
        assertThat(unsup.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(unsup.getBody()).get("answer").asText())
                .isEqualTo("I can't answer that from this match's data.");

        // 3 more calls -> total 5 in 30s, then 6th -> 429
        for (int i = 0; i < 3; i++) {
            assertThat(rest.exchange(base() + "/matches/demo/ask", HttpMethod.POST,
                    new HttpEntity<>(Map.of("question", "Who is top scorer?"), authHeaders(fanToken)),
                    String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        }
        ResponseEntity<String> sixth = rest.exchange(base() + "/matches/demo/ask", HttpMethod.POST,
                new HttpEntity<>(Map.of("question", "What is the run rate?"), authHeaders(fanToken)), String.class);
        assertThat(sixth.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }
}
