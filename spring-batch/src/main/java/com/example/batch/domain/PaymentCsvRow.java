package com.example.batch.domain;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

/**
 * One raw line of the CSV file (reader output, processor input).
 *
 * <p><b>LEARN:</b> keep the raw row separate from the entity. Everything is validated in the
 * processor, and {@code valueDate} stays a String so that a bad date is a <i>business</i> error we
 * can skip, instead of a binding error inside the reader.
 */
@Getter
@Setter
public class PaymentCsvRow {

    @NotBlank
    private String paymentRef;

    @NotBlank
    private String customerId;

    @NotNull
    @Positive
    private BigDecimal amount;

    @NotBlank
    @Pattern(regexp = "[A-Z]{3}")
    private String currency;

    @NotBlank
    private String valueDate;
}
