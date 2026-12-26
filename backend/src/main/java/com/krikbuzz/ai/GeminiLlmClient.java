package com.krikbuzz.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
public class GeminiLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiLlmClient.class);

    private final String provider;
    private final String apiKey;
    private final String model;
    private final HttpClient client;
    private final ObjectMapper objectMapper;

    public GeminiLlmClient(@Value("${llm.provider:gemini}") String provider,
                           @Value("${llm.api-key:}") String apiKey,
                           @Value("${llm.model:gemini-1.5-flash}") String model,
                           ObjectMapper objectMapper) {
        this.provider = provider == null ? "gemini" : provider.trim().toLowerCase();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.objectMapper = objectMapper;
        this.client = HttpClient.newHttpClient();
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    @Override
    public String complete(String systemPrompt, String userPrompt, int timeoutMs) {
        if (!isConfigured()) {
            return null;
        }
        try {
            if (!"gemini".equals(provider)) {
                log.warn("Unsupported LLM provider '{}'; falling back", provider);
                return null;
            }
            Map<String, Object> payload = Map.of(
                    "systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))),
                    "contents", List.of(Map.of("parts", List.of(Map.of("text", userPrompt))))
            );
            String body = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + model
                            + ":generateContent?key=" + apiKey))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .build();
            HttpResponse<String> resp = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                log.warn("LLM HTTP status {}", resp.statusCode());
                return null;
            }
            JsonNode root = objectMapper.readTree(resp.body());
            JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
            return textNode.isMissingNode() || textNode.isNull() ? null : textNode.asText();
        } catch (Exception e) {
            log.warn("LLM request failed: {}", e.getMessage());
            return null;
        }
    }
}
