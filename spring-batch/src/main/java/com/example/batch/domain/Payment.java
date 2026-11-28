package com.example.batch.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * A payment loaded from a feed file.
 *
 * <p><b>LEARN:</b> the id is the <i>business key</i> ({@code paymentRef}) and is assigned by us.
 * With an assigned id, {@code JpaItemWriter.usePersist(true)} issues a plain INSERT, whereas the
 * default {@code merge()} would first SELECT every row. Duplicate refs then fail fast on the
 * primary key, which makes reloading a file idempotent-ish (see docs/03).
 */
@Entity
@Table(name = "payments")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor
public class Payment {

    @Id
    @Column(name = "payment_ref")
    private String paymentRef;

    @Column(name = "customer_id")
    private String customerId;

    @Column(name = "customer_name")
    private String customerName;

    private BigDecimal amount;

    private String currency;

    @Column(name = "value_date")
    private LocalDate valueDate;

    @Enumerated(EnumType.STRING)
    private PaymentStatus status;

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
