package com.krikbuzz.chat.dto;

public record ChatMessageDto(Long id, String matchId, Long userId, String name, String text, String createdAt) {
}
