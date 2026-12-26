package com.krikbuzz.ai;

public interface LlmClient {

    String complete(String systemPrompt, String userPrompt, int timeoutMs);

    boolean isConfigured();
}
