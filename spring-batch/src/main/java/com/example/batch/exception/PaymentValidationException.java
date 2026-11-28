package com.example.batch.exception;

/** A row violates a validation rule. Configured as SKIPPABLE in the load step. */
public class PaymentValidationException extends RuntimeException {
    public PaymentValidationException(String message) {
        super(message);
    }
}
