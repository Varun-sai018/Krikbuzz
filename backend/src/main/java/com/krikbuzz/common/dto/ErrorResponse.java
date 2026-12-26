package com.krikbuzz.common.dto;

import com.krikbuzz.common.exception.ErrorCode;

/** Canonical JSON error envelope matching the API contract. */
public record ErrorResponse(Error error) {

    public record Error(String code, String message) {
    }

    public ErrorResponse(ErrorCode code, String message) {
        this(new Error(code.getCode(), message));
    }
}
