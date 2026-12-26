package com.krikbuzz.common.exception;

/** Domain exception mapping cleanly to structured API error responses. */
public class AppException extends RuntimeException {

    private final int status;
    private final ErrorCode code;

    public AppException(int status, ErrorCode code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int getStatus() {
        return status;
    }

    public ErrorCode getCode() {
        return code;
    }
}
