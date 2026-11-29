package com.benchos.api.shared.exception;

/**
 * Thrown when an operation requires an active subscription or a higher plan tier (HTTP 402).
 */
public class PaymentRequiredException extends RuntimeException {

    private final String errorCode;

    public PaymentRequiredException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
