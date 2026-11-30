package com.tradingapp.accounts.api;

import com.tradingapp.accounts.domain.ProviderException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Every error as an RFC 9457 problem with our {@code code}; provider details never leak out. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> api(ApiException e) {
        return problem(e.code(), e.getMessage());
    }

    @ExceptionHandler(ProviderException.class)
    ResponseEntity<ProblemDetail> provider(ProviderException e) {
        ErrorCode code = switch (e.code()) {
            case CONSENT_EXPIRED -> ErrorCode.CONSENT_EXPIRED;
            case RATE_LIMITED -> ErrorCode.RATE_LIMITED;
            case PROVIDER_UNAVAILABLE -> ErrorCode.PROVIDER_UNAVAILABLE;
            case ACCOUNT_NOT_FOUND -> ErrorCode.NOT_FOUND;
        };
        return problem(code, e.getMessage());
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    ResponseEntity<ProblemDetail> badParameter(Exception e) {
        String name = e instanceof MethodArgumentTypeMismatchException m
                ? m.getName()
                : ((MissingServletRequestParameterException) e).getParameterName();
        return problem(ErrorCode.INVALID_REQUEST, "Invalid or missing parameter '" + name + "'.");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ProblemDetail> noResource(NoResourceFoundException e) {
        return problem(ErrorCode.NOT_FOUND, "Not found.");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> unexpected(Exception e) {
        log.error("Unexpected error", e);
        return problem(ErrorCode.INTERNAL, "Unexpected error.");
    }

    static ResponseEntity<ProblemDetail> problem(ErrorCode code, String detail) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(code.status(), detail);
        body.setProperty("code", code.name());
        return ResponseEntity.status(code.status()).body(body);
    }
}
