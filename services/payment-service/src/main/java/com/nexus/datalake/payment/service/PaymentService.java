package com.nexus.datalake.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

import com.nexus.datalake.payment.domain.Payment;
import com.nexus.datalake.payment.domain.PaymentMethod;
import com.nexus.datalake.payment.domain.PaymentRepository;
import com.nexus.datalake.payment.domain.PaymentStatus;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payment use cases (spec §4.4, §4.7). Rules on the API path: amount &gt; 0 (API layer),
 * currency is always USD, a payment is never completed twice, a refund only follows a
 * completion, and {@code payment_date} is set on completion.
 */
@Service
@Transactional
public class PaymentService {

    private final PaymentRepository repository;

    private final Clock clock;

    public PaymentService(PaymentRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** Bills an instalment of a policy: a new PENDING payment. */
    public Payment bill(long policyId, long customerId, BigDecimal amount, LocalDate dueDate) {
        return this.repository.saveAndFlush(new Payment(policyId, customerId, amount, dueDate));
    }

    @Transactional(readOnly = true)
    public Payment get(long paymentId) {
        return this.repository.findById(paymentId).orElseThrow(() -> new PaymentNotFoundException(paymentId));
    }

    public Payment complete(long paymentId, PaymentMethod method) {
        Payment payment = lockedFor(paymentId, PaymentStatus.COMPLETED);
        payment.complete(method, Instant.now(this.clock));
        return this.repository.saveAndFlush(payment);
    }

    public Payment fail(long paymentId) {
        Payment payment = lockedFor(paymentId, PaymentStatus.FAILED);
        payment.fail();
        return this.repository.saveAndFlush(payment);
    }

    public Payment refund(long paymentId) {
        Payment payment = lockedFor(paymentId, PaymentStatus.REFUNDED);
        payment.refund();
        return this.repository.saveAndFlush(payment);
    }

    /** Loads the payment with a row lock and checks that it may move to {@code target}. */
    private Payment lockedFor(long paymentId, PaymentStatus target) {
        Payment payment = this.repository.findForUpdate(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));
        PaymentStatus current = payment.currentStatus().orElseThrow(() -> new PaymentStateException(
                "Payment " + paymentId + " has an unrecognised status '" + payment.getStatus() + "'"));
        if (!current.canTransitionTo(target)) {
            throw new PaymentStateException("Payment " + paymentId + " cannot move from " + current + " to " + target);
        }
        return payment;
    }
}
