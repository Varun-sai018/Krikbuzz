package com.krikbuzz.contract;

import static org.assertj.core.api.Assertions.assertThat;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.auth.dto.AuthResponse;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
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
class MatchPredictionContractTest {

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

    @Autowired
    ObjectMapper objectMapper;

    static String fanToken;
    static String fan2Token;
    static String adminToken;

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
    void publicMatchEndpointsAndRoleGuards() throws Exception {
        ResponseEntity<String> listRes = rest.getForEntity(base() + "/matches", String.class);
        assertThat(listRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listRes.getBody()).contains("\"demo\"");

        ResponseEntity<String> getRes = rest.getForEntity(base() + "/matches/demo", String.class);
        assertThat(getRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode matchNode = objectMapper.readTree(getRes.getBody());
        assertThat(matchNode.get("id").asText()).isEqualTo("demo");
        assertThat(matchNode.get("nextPredictableOver").get("over").asInt()).isEqualTo(1);

        // Sign up two fans + log in admin
        fanToken = rest.postForEntity(base() + "/auth/signup",
                Map.of("email", "fan1@test.local", "password", "Password1!", "name", "Fan One"),
                AuthResponse.class).getBody().token();
        fan2Token = rest.postForEntity(base() + "/auth/signup",
                Map.of("email", "fan2@test.local", "password", "Password1!", "name", "Fan Two"),
                AuthResponse.class).getBody().token();
        adminToken = rest.postForEntity(base() + "/auth/login",
                Map.of("email", "admin@test.local", "password", "admin-secret"),
                AuthResponse.class).getBody().token();

        // Simulate role guards: 401 anon, 403 fan, 400 invalid count
        ResponseEntity<String> anonSim = rest.postForEntity(base() + "/matches/demo/simulate",
                Map.of("balls", 1), String.class);
        assertThat(anonSim.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<String> fanSim = rest.exchange(base() + "/matches/demo/simulate", HttpMethod.POST,
                new HttpEntity<>(Map.of("balls", 1), authHeaders(fanToken)), String.class);
        assertThat(fanSim.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<String> badCount = rest.exchange(base() + "/matches/demo/simulate", HttpMethod.POST,
                new HttpEntity<>(Map.of("balls", 37), authHeaders(adminToken)), String.class);
        assertThat(badCount.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @Order(2)
    void predictionLockingScoringAndLeaderboard() throws Exception {
        // Fan1 predicts over 1 -> 200
        ResponseEntity<String> p1 = rest.exchange(base() + "/matches/demo/predictions", HttpMethod.POST,
                new HttpEntity<>(Map.of("innings", 1, "over", 1, "bucket", "6-10"), authHeaders(fanToken)),
                String.class);
        assertThat(p1.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Duplicate prediction for over 1 -> 409
        ResponseEntity<String> dup = rest.exchange(base() + "/matches/demo/predictions", HttpMethod.POST,
                new HttpEntity<>(Map.of("innings", 1, "over", 1, "bucket", "0-5"), authHeaders(fanToken)),
                String.class);
        assertThat(dup.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Simulate 1 ball -> over 1 has started
        ResponseEntity<String> sim1 = rest.exchange(base() + "/matches/demo/simulate", HttpMethod.POST,
                new HttpEntity<>(Map.of("balls", 1), authHeaders(adminToken)), String.class);
        assertThat(sim1.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Late prediction for over 1 by Fan2 -> 409
        ResponseEntity<String> late = rest.exchange(base() + "/matches/demo/predictions", HttpMethod.POST,
                new HttpEntity<>(Map.of("innings", 1, "over", 1, "bucket", "0-5"), authHeaders(fan2Token)),
                String.class);
        assertThat(late.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Fan2 predicts over 2 while over 1 is active -> 200
        ResponseEntity<String> p2 = rest.exchange(base() + "/matches/demo/predictions", HttpMethod.POST,
                new HttpEntity<>(Map.of("innings", 1, "over", 2, "bucket", "0-5"), authHeaders(fan2Token)),
                String.class);
        assertThat(p2.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Simulate enough balls to guarantee over 1 completes (max 10 deliveries including any wides/no-balls)
        for (int i = 0; i < 12; i++) {
            JsonNode m = objectMapper.readTree(rest.getForEntity(base() + "/matches/demo", String.class).getBody());
            if (m.get("score").get("legalBalls").asInt() >= 6) {
                break;
            }
            rest.exchange(base() + "/matches/demo/simulate", HttpMethod.POST,
                    new HttpEntity<>(Map.of("balls", 1), authHeaders(adminToken)), String.class);
        }

        // Verify stored balls totals match match score
        JsonNode matchAfter = objectMapper.readTree(rest.getForEntity(base() + "/matches/demo", String.class).getBody());
        JsonNode ballsAfter = objectMapper.readTree(rest.getForEntity(base() + "/matches/demo/balls?since=0", String.class).getBody())
                .get("balls");
        int sumRuns = 0;
        for (JsonNode b : ballsAfter) {
            sumRuns += b.get("runsBat").asInt() + b.get("extras").asInt();
        }
        assertThat(matchAfter.get("score").get("runs").asInt()).isEqualTo(sumRuns);

        // Verify Fan1 prediction was scored and appears on leaderboard
        JsonNode myPreds = objectMapper.readTree(
                rest.exchange(base() + "/matches/demo/predictions/me", HttpMethod.GET,
                        new HttpEntity<>(authHeaders(fanToken)), String.class).getBody()
        ).get("predictions");
        assertThat(myPreds.get(0).get("points").isNull()).isFalse();

        JsonNode lb = objectMapper.readTree(rest.getForEntity(base() + "/matches/demo/leaderboard", String.class).getBody())
                .get("leaderboard");
        assertThat(lb.size()).isGreaterThanOrEqualTo(2);
    }

    @Test
    @Order(3)
    void webSocketReplayHasNoGapsOrDuplicates() throws Exception {
        JsonNode before = objectMapper.readTree(rest.getForEntity(base() + "/matches/demo", String.class).getBody());
        int currentSeq = before.get("lastSeq").asInt();
        int replaySince = Math.max(0, currentSeq - 4);
        int extraBalls = 5;
        int expectedTotal = (currentSeq - replaySince) + extraBalls;

        List<Integer> receivedSeqs = new CopyOnWriteArrayList<>();
        CountDownLatch latch = new CountDownLatch(expectedTotal);

        StandardWebSocketClient client = new StandardWebSocketClient();
        WebSocketSession session = client.execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession sess, TextMessage message) throws Exception {
                JsonNode node = objectMapper.readTree(message.getPayload());
                if ("ball".equals(node.path("type").asText())) {
                    receivedSeqs.add(node.get("seq").asInt());
                    latch.countDown();
                }
            }
        }, URI.create("ws://localhost:" + port + "/ws?matchId=demo&since=" + replaySince).toString()).get(5, TimeUnit.SECONDS);

        // Trigger live balls while replay/buffering is running
        rest.exchange(base() + "/matches/demo/simulate", HttpMethod.POST,
                new HttpEntity<>(Map.of("balls", extraBalls), authHeaders(adminToken)), String.class);

        boolean completed = latch.await(10, TimeUnit.SECONDS);
        session.close();

        assertThat(completed).isTrue();
        List<Integer> expected = new ArrayList<>();
        for (int s = replaySince + 1; s <= currentSeq + extraBalls; s++) {
            expected.add(s);
        }
        Set<Integer> unique = new HashSet<>(receivedSeqs);
        assertThat(receivedSeqs).hasSize(expected.size());
        assertThat(unique).hasSize(expected.size());
        assertThat(receivedSeqs).containsExactlyElementsOf(expected);
    }

    @Test
    @Order(4)
    void unknownMatchReturns404ErrorEnvelope() throws Exception {
        ResponseEntity<String> missingMatch = rest.getForEntity(base() + "/matches/unknown-id", String.class);
        assertThat(missingMatch.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        JsonNode errNode = objectMapper.readTree(missingMatch.getBody()).get("error");
        assertThat(errNode.get("code").asText()).isEqualTo("not_found");

        ResponseEntity<String> missingBalls =
                rest.getForEntity(base() + "/matches/unknown-id/balls?since=0", String.class);
        assertThat(missingBalls.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
