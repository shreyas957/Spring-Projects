package com.example.batch.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** Row for the {@code payment_outbox} table. A class with getters (not a record) so that
 *  {@code JdbcBatchItemWriter.beanMapped()} can map {@code :paymentRef} / {@code :payload}. */
@Getter
@AllArgsConstructor
public class OutboxMessage {
    private final String paymentRef;
    private final String payload;
}
