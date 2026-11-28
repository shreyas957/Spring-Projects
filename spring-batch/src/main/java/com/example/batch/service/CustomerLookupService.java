package com.example.batch.service;

import java.util.List;
import java.util.Optional;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads reference data from the SECOND database.
 *
 * <p><b>LEARN:</b> {@code @Transactional("customerTransactionManager")} picks the right manager by
 * bean name. This runs inside the chunk transaction of the FEED DB, but it is a different,
 * independent transaction: there is NO atomicity across the two databases (no XA here).
 */
@Service
@RequiredArgsConstructor
public class CustomerLookupService {

    private final JdbcTemplate customerJdbcTemplate;

    @Transactional(transactionManager = "customerTransactionManager", readOnly = true)
    public Optional<String> findName(String customerId) {
        List<String> names = customerJdbcTemplate.queryForList(
                "SELECT full_name FROM customers WHERE customer_id = ?", String.class, customerId);
        return names.stream().findFirst();
    }
}
