package com.example.batch.repository;

import com.example.batch.domain.Payment;
import com.example.batch.domain.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data repository. {@code findByStatus(status, pageable)} is the shape that
 * {@code RepositoryItemReader} needs: last parameter {@link Pageable}, return type {@link Page}.
 */
public interface PaymentRepository extends JpaRepository<Payment, String> {

    Page<Payment> findByStatus(PaymentStatus status, Pageable pageable);

    long countByStatus(PaymentStatus status);
}
