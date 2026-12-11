package com.nexus.datalake.payment.domain;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /**
     * Loads and locks the row ({@code SELECT … FOR UPDATE}) for a status transition, so two
     * concurrent "complete" calls cannot both succeed: a payment is never completed twice.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.paymentId = :paymentId")
    Optional<Payment> findForUpdate(@Param("paymentId") Long paymentId);
}
