package com.krikbuzz.common;

public enum ErrorCode {
    INVALID_REQUEST("invalid_request"),
    DUPLICATE_EMAIL("duplicate_email"),
    INVALID_CREDENTIALS("invalid_credentials"),
    UNAUTHENTICATED("unauthenticated"),
    FORBIDDEN("forbidden"),
    NOT_FOUND("not_found"),
    CONFLICT("conflict"),
    RATE_LIMITED("rate_limited"),
    UNPROCESSABLE_ENTITY("unprocessable_entity"),
    TOO_MANY_REQUESTS("too_many_requests");

    private final String code;

    ErrorCode(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
