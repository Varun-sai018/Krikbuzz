package com.krikbuzz.common.exception;

/** Machine-readable error codes returned under {"error":{"code","message"}}. */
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
    METHOD_NOT_ALLOWED("method_not_allowed"),
    INTERNAL_ERROR("internal_error");

    private final String code;

    ErrorCode(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
