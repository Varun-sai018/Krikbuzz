package com.krikbuzz.common;

public record ErrorResponse(Error error) {

    public record Error(String code, String message) {
    }

    public ErrorResponse(int status, ErrorCode code, String message) {
        this(new Error(code.getCode(), message));
    }
}
