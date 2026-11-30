package com.tradingapp.orders.api;

import org.springframework.http.HttpStatus;

/** The service's error codes, sent as {@code code} in problem details. */
public enum ErrorCode {
    INVALID_REQUEST(HttpStatus.BAD_REQUEST),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
    /** The verifier's pre-action check said no. */
    VERIFIER_DENIED(HttpStatus.FORBIDDEN),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    PREVIEW_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** The preview is older than its 2 minutes: preview again. */
    PREVIEW_EXPIRED(HttpStatus.CONFLICT),
    /** The preview was already placed (with another idempotency key). */
    PREVIEW_ALREADY_USED(HttpStatus.CONFLICT),
    ORDER_NOT_CANCELLABLE(HttpStatus.CONFLICT),
    /** The order failed validation; {@code errors} lists each problem and its field. */
    VALIDATION_FAILED(HttpStatus.UNPROCESSABLE_CONTENT),
    /** The idempotency key was already used for a different preview. */
    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_CONTENT),
    /** The verifier didn't answer in time; risky actions fail closed. */
    VERIFIER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE),
    INTERNAL(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
