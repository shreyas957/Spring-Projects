package com.example.batch.batch.processor;

import java.util.Set;
import java.util.stream.Collectors;

import com.example.batch.domain.Payment;
import com.example.batch.domain.PaymentCsvRow;
import com.example.batch.exception.PaymentValidationException;
import com.example.batch.exception.UnknownCustomerException;
import com.example.batch.mapper.PaymentMapper;
import com.example.batch.service.CustomerLookupService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.stereotype.Component;

/**
 * Validates, filters, enriches and maps a CSV row to a {@link Payment}.
 *
 * <p><b>LEARN - three possible outcomes of a processor:</b>
 * <ol>
 *   <li><b>return an object</b> - item continues to the writer;</li>
 *   <li><b>return {@code null}</b> - item is <i>filtered</i> (counted in {@code filterCount}, NOT an error);</li>
 *   <li><b>throw</b> - item is <i>skipped</i> if the exception is skippable, otherwise the step fails.</li>
 * </ol>
 * Keep processors idempotent and side-effect free: with fault tolerance a chunk can be
 * re-processed after a rollback.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentProcessor implements ItemProcessor<PaymentCsvRow, Payment> {

    private static final Set<String> SUPPORTED_CURRENCIES = Set.of("SGD", "USD", "EUR", "INR");

    private final Validator validator;
    private final CustomerLookupService customers;
    private final PaymentMapper mapper;

    @Override
    public Payment process(PaymentCsvRow row) {
        Set<ConstraintViolation<PaymentCsvRow>> violations = validator.validate(row);
        if (!violations.isEmpty()) {
            String msg = violations.stream()
                    .map(v -> v.getPropertyPath() + " " + v.getMessage())
                    .collect(Collectors.joining("; "));
            throw new PaymentValidationException(row.getPaymentRef() + ": " + msg);
        }
        if (!SUPPORTED_CURRENCIES.contains(row.getCurrency())) {
            log.debug("Filtering {} - unsupported currency {}", row.getPaymentRef(), row.getCurrency());
            return null; // filtered, not an error
        }
        String name = customers.findName(row.getCustomerId())
                .orElseThrow(() -> new UnknownCustomerException(row.getCustomerId()));

        Payment payment = mapper.toEntity(row); // may throw DateTimeParseException (skippable)
        payment.setCustomerName(name);
        return payment;
    }
}
