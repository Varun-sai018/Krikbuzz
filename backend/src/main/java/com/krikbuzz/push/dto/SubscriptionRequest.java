package com.krikbuzz.push.dto;

import java.util.Map;

public record SubscriptionRequest(String matchId, String endpoint, Map<String, String> keys) {
}
