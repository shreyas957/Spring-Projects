package com.example.batchlab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import com.example.batch.batch.processor.PaymentProcessor;
import com.example.batch.domain.Payment;
import com.example.batch.domain.PaymentCsvRow;
import com.example.batch.domain.PaymentStatus;
import com.example.batch.exception.PaymentValidationException;
import com.example.batch.exception.UnknownCustomerException;
import com.example.batch.mapper.PaymentMapperImpl;
import com.example.batch.service.CustomerLookupService;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pure unit test: no Spring context, so it runs in milliseconds. Test processors like this first. */
class PaymentProcessorTest {

    private CustomerLookupService customers;
    private PaymentProcessor processor;

    @BeforeEach
    void setUp() {
        customers = mock(CustomerLookupService.class);
        processor = new PaymentProcessor(Validation.buildDefaultValidatorFactory().getValidator(),
                customers, new PaymentMapperImpl());
    }

    private PaymentCsvRow row(String amount, String currency, String date) {
        PaymentCsvRow r = new PaymentCsvRow();
        r.setPaymentRef("PAY-1");
        r.setCustomerId("C001");
        r.setAmount(new BigDecimal(amount));
        r.setCurrency(currency);
        r.setValueDate(date);
        return r;
    }

    @Test
    void validRowIsMappedAndEnriched() {
        when(customers.findName("C001")).thenReturn(Optional.of("Alice Tan"));
        Payment p = processor.process(row("10.50", "SGD", "2026-11-29"));
        assertThat(p.getCustomerName()).isEqualTo("Alice Tan");
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.NEW);
        assertThat(p.getValueDate()).hasToString("2026-11-29");
    }

    @Test
    void negativeAmountIsRejected() {
        assertThatThrownBy(() -> processor.process(row("-1", "SGD", "2026-11-29")))
                .isInstanceOf(PaymentValidationException.class);
    }

    @Test
    void unsupportedCurrencyIsFilteredNotFailed() {
        assertThat(processor.process(row("5", "XYZ", "2026-11-29"))).isNull();
    }

    @Test
    void unknownCustomerThrows() {
        when(customers.findName("C001")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> processor.process(row("5", "SGD", "2026-11-29")))
                .isInstanceOf(UnknownCustomerException.class);
    }
}
