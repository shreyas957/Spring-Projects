package com.example.batch.domain;

/** Life cycle of a loaded payment. NEW = waiting for the outbox job, SENT = published. */
public enum PaymentStatus { NEW, SENT }
