package com.krikbuzz.chat.dto;

import java.util.List;

public record ChatListResponse(List<ChatMessageDto> messages) {
}
