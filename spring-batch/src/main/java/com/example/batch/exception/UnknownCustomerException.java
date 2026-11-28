package com.example.batch.exception;

/** The customer id does not exist in the customer DB. Configured as SKIPPABLE. */
public class UnknownCustomerException extends RuntimeException {
    public UnknownCustomerException(String customerId) {
        super("Unknown customer: " + customerId);
    }
}
