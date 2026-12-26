package com.krikbuzz.auth;

public record AuthResponse(String token, UserDto user) {
    public record UserDto(Long id, String email, String name, String role) {
    }
}
