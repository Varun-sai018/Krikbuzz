package com.krikbuzz.ai.service;

/** Provider-agnostic text completion client with per-request timeouts. */
public interface LlmClient {

    String complete(String systemPrompt, String userPrompt, int timeoutMs);

    boolean isConfigured();
}
