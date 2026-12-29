package com.thinklab.kit.domain;

import java.util.Objects;

/**
 * Base class of every business rule and domain invariant violation.
 *
 * <p>Plain Java on purpose: a service's domain layer extends it, and that layer stays free of any framework
 * (hexagonal architecture, ADR-001 of every service).
 *
 * <p>The error code follows {@code ERR-<DOMAIN>-00<HTTP status>} ({@code ERR-DRR-00404}). The last three digits are what
 * {@link com.thinklab.kit.web.GlobalExceptionHandler} answers with, so a new exception needs no mapping anywhere (ADR-006).
 */
public abstract class BusinessException extends RuntimeException {

    private final String errorCode;

    protected BusinessException(String errorCode, String message) {
        super(validateMessage(message));
        this.errorCode = validateErrorCode(errorCode);
    }

    protected BusinessException(String errorCode, String message, Throwable cause) {
        super(validateMessage(message), Objects.requireNonNull(cause, "Root cause cannot be null."));
        this.errorCode = validateErrorCode(errorCode);
    }

    public String getErrorCode() {
        return errorCode;
    }

    private static String validateErrorCode(String errorCode) {
        Objects.requireNonNull(errorCode, "Domain Exception constraint violated: errorCode cannot be null.");
        if (errorCode.isBlank()) {
            throw new IllegalArgumentException("Domain Exception constraint violated: errorCode cannot be blank.");
        }
        return errorCode;
    }

    private static String validateMessage(String message) {
        Objects.requireNonNull(message, "Domain Exception constraint violated: message cannot be null.");
        if (message.isBlank()) {
            throw new IllegalArgumentException("Domain Exception constraint violated: message cannot be blank.");
        }
        return message;
    }
}
