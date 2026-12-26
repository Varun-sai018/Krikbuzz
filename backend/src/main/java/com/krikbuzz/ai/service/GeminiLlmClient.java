package com.krikbuzz.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.common.config.AppProperties.LlmProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Configurable LLM HTTP client supporting Gemini and OpenAI-compatible providers (Groq, OpenRouter, OpenAI). */
@Component
public class GeminiLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiLlmClient.class);

    private static final String DEFAULT_GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models";
    private static final String DEFAULT_GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
    private static final String DEFAULT_OPENROUTER_URL = "https://openrouter.ai/api/v1/chat/completions";
    private static final String DEFAULT_OPENAI_URL = "https://api.openai.com/v1/chat/completions";

    private final String provider;
    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final HttpClient client;
    private final ObjectMapper objectMapper;

    public GeminiLlmClient(LlmProperties properties, ObjectMapper objectMapper) {
        this.provider = properties.provider() == null ? "gemini" : properties.provider().trim().toLowerCase();
        this.apiKey = properties.apiKey() == null ? "" : properties.apiKey().trim();
        this.model = properties.model() == null ? "" : properties.model().trim();
        this.baseUrl = properties.baseUrl() == null ? "" : properties.baseUrl().trim();
        this.objectMapper = objectMapper;
        this.client = HttpClient.newHttpClient();
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isBlank() && !model.isBlank();
    }

    @Override
    public String complete(String systemPrompt, String userPrompt, int timeoutMs) {
        if (!isConfigured()) {
            return null;
        }
        try {
            return switch (provider) {
                case "gemini" -> callGemini(systemPrompt, userPrompt, timeoutMs);
                case "groq", "openrouter", "openai" -> callOpenAiCompatible(systemPrompt, userPrompt, timeoutMs);
                default -> {
                    log.warn("Unsupported LLM provider '{}'; falling back", provider);
                    yield null;
                }
            };
        } catch (Exception e) {
            log.warn("LLM request failed ({}): {}", provider, e.getMessage());
            return null;
        }
    }

    private String callGemini(String systemPrompt, String userPrompt, int timeoutMs) throws Exception {
        String rootUrl = baseUrl.isBlank() ? DEFAULT_GEMINI_BASE_URL : stripTrailingSlash(baseUrl);
        URI uri = URI.create(rootUrl + "/" + model + ":generateContent");
        Map<String, Object> payload = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))),
                "contents", List.of(Map.of("parts", List.of(Map.of("text", userPrompt)))));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri)
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                .timeout(Duration.ofMillis(timeoutMs))
                .build();
        HttpResponse<String> resp = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            log.warn("Gemini LLM HTTP status {} for model {}", resp.statusCode(), model);
            return null;
        }
        JsonNode root = objectMapper.readTree(resp.body());
        JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
        return textNode.isMissingNode() || textNode.isNull() ? null : textNode.asText();
    }

    private String callOpenAiCompatible(String systemPrompt, String userPrompt, int timeoutMs) throws Exception {
        String endpoint = switch (provider) {
            case "groq" -> baseUrl.isBlank() ? DEFAULT_GROQ_URL : baseUrl;
            case "openrouter" -> baseUrl.isBlank() ? DEFAULT_OPENROUTER_URL : baseUrl;
            default -> baseUrl.isBlank() ? DEFAULT_OPENAI_URL : baseUrl;
        };
        Map<String, Object> payload = Map.of(
                "model", model,
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                .timeout(Duration.ofMillis(timeoutMs))
                .build();
        HttpResponse<String> resp = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            log.warn("LLM provider {} HTTP status {} for model {}", provider, resp.statusCode(), model);
            return null;
        }
        JsonNode root = objectMapper.readTree(resp.body());
        JsonNode textNode = root.path("choices").path(0).path("message").path("content");
        return textNode.isMissingNode() || textNode.isNull() ? null : textNode.asText();
    }

    private static String stripTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
