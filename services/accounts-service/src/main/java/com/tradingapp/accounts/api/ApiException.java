package com.tradingapp.accounts.api;

/** An error answered with its {@link ErrorCode}'s status and a readable message. */
public class ApiException extends RuntimeException {

    private final ErrorCode code;

    public ApiException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
