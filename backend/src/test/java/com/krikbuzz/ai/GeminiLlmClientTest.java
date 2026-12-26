package com.krikbuzz.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.ai.service.GeminiLlmClient;
import com.krikbuzz.common.config.AppProperties.LlmProperties;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class GeminiLlmClientTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private LlmProperties props(String provider, String apiKey, String model, String baseUrl) {
        return new LlmProperties(
                provider,
                apiKey,
                model,
                baseUrl,
                500,
                500,
                500,
                500,
                12,
                new LlmProperties.ExecutorProperties(1, 2, 10, 1));
    }

    @Test
    void parsesGeminiAndOpenAiResponsesAndFallsBackOnErrorOrTimeout() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();

        server.createContext("/gemini/gemini-test:generateContent", ex -> {
            assertThat(ex.getRequestHeaders().getFirst("x-goog-api-key")).isEqualTo("good-key");
            byte[] body = """
                    {"candidates":[{"content":{"parts":[{"text":"Crisp four through covers!"}]}}]}
                    """.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
        });

        server.createContext("/openai/chat", ex -> {
            assertThat(ex.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer good-key");
            byte[] body = """
                    {"choices":[{"message":{"content":"ALLOW"}}]}
                    """.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
        });

        server.createContext("/fail/gemini-test:generateContent", ex -> {
            ex.sendResponseHeaders(401, -1);
            ex.close();
        });

        server.createContext("/slow/gemini-test:generateContent", ex -> {
            try {
                Thread.sleep(400);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
        });

        server.start();
        ObjectMapper mapper = new ObjectMapper();

        GeminiLlmClient gemini = new GeminiLlmClient(
                props("gemini", "good-key", "gemini-test", "http://127.0.0.1:" + port + "/gemini"), mapper);
        assertThat(gemini.complete("sys", "user", 1000)).isEqualTo("Crisp four through covers!");

        GeminiLlmClient groq = new GeminiLlmClient(
                props("groq", "good-key", "llama-test", "http://127.0.0.1:" + port + "/openai/chat"), mapper);
        assertThat(groq.complete("sys", "user", 1000)).isEqualTo("ALLOW");

        GeminiLlmClient unauthorized = new GeminiLlmClient(
                props("gemini", "bad-key", "gemini-test", "http://127.0.0.1:" + port + "/fail"), mapper);
        assertThat(unauthorized.complete("sys", "user", 1000)).isNull();

        GeminiLlmClient timedOut = new GeminiLlmClient(
                props("gemini", "good-key", "gemini-test", "http://127.0.0.1:" + port + "/slow"), mapper);
        assertThat(timedOut.complete("sys", "user", 100)).isNull();
    }
}
