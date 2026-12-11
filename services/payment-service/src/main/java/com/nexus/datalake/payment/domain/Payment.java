package com.nexus.datalake.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

/**
 * A row of {@code payment_db.public.payments}: one billed instalment and its settlement
 * (spec §4.4). The schema is owned by the Flyway migrations; Hibernate only validates it.
 *
 * <p>{@code status} and {@code method} are kept as stored strings, so rows from the legacy
 * import path with out-of-enum values can still be loaded. {@code created_at} and
 * {@code updated_at} are written by the database.
 */
@Entity
@Table(name = "payments")
public class Payment {

    /** Single currency (ADR-013). */
    public static final String CURRENCY = "USD";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "payment_id")
    private Long paymentId;

    @Column(name = "policy_id", nullable = false)
    private Long policyId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "payment_date")
    private Instant paymentDate;

    @Column(name = "method", length = 20)
    private String method;

    @Column(name = "status", nullable = false, length = 12)
    private String status;

    @Generated(event = EventType.INSERT)
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Generated(event = { EventType.INSERT, EventType.UPDATE })
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Payment() {
        // for JPA
    }

    /** A newly billed instalment: PENDING, in USD, not yet paid. */
    public Payment(long policyId, long customerId, BigDecimal amount, LocalDate dueDate) {
        this.policyId = policyId;
        this.customerId = customerId;
        this.amount = amount;
        this.currency = CURRENCY;
        this.dueDate = dueDate;
        this.status = PaymentStatus.PENDING.name();
    }

    public Optional<PaymentStatus> currentStatus() {
        return PaymentStatus.fromStored(this.status);
    }

    /** Settles the instalment: the caller has checked the transition. */
    public void complete(PaymentMethod method, Instant when) {
        this.method = method.name();
        this.paymentDate = when;
        this.status = PaymentStatus.COMPLETED.name();
    }

    /** A collection attempt failed; method and payment date stay unset. */
    public void fail() {
        this.status = PaymentStatus.FAILED.name();
    }

    /** Refunds a completed payment; its payment date and method are kept. */
    public void refund() {
        this.status = PaymentStatus.REFUNDED.name();
    }

    public Long getPaymentId() {
        return this.paymentId;
    }

    public Long getPolicyId() {
        return this.policyId;
    }

    public Long getCustomerId() {
        return this.customerId;
    }

    public BigDecimal getAmount() {
        return this.amount;
    }

    public String getCurrency() {
        return this.currency;
    }

    public LocalDate getDueDate() {
        return this.dueDate;
    }

    public Instant getPaymentDate() {
        return this.paymentDate;
    }

    public String getMethod() {
        return this.method;
    }

    public String getStatus() {
        return this.status;
    }

    public Instant getCreatedAt() {
        return this.createdAt;
    }

    public Instant getUpdatedAt() {
        return this.updatedAt;
    }
}
