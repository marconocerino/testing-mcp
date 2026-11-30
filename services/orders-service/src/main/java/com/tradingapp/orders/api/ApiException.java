package com.tradingapp.orders.api;

import com.tradingapp.orders.domain.OrderError;
import java.util.List;

/** An error answered with its {@link ErrorCode}'s status, a readable message and any field errors. */
public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final List<OrderError> errors;

    public ApiException(ErrorCode code, String message) {
        this(code, message, List.of());
    }

    public ApiException(ErrorCode code, String message, List<OrderError> errors) {
        super(message);
        this.code = code;
        this.errors = List.copyOf(errors);
    }

    public ErrorCode code() {
        return code;
    }

    public List<OrderError> errors() {
        return errors;
    }
}
