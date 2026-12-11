package com.nexus.datalake.policy.domain;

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
import org.hibernate.generator.EventType;

/**
 * A row of {@code policy_db.public.policies} (spec §4.3). The schema is owned by the
 * Flyway migrations; Hibernate only validates it.
 *
 * <p>{@code policy_type}, {@code billing_frequency} and {@code status} are kept as the
 * stored strings, not JPA enums: rows from the legacy import path may hold values outside
 * the enums (POL-003), and loading such a row must not fail. The typed views
 * ({@link #currentStatus()}) return empty for unknown values.
 *
 * <p>{@code policy_number}, {@code created_at} and {@code updated_at} are written by the
 * database (trigger and defaults) and read back by Hibernate after each write.
 */
@Entity
@Table(name = "policies")
public class Policy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "policy_id")
    private Long policyId;

    @Generated(event = EventType.INSERT)
    @Column(name = "policy_number", nullable = false, length = 20)
    private String policyNumber;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "policy_type", nullable = false, length = 20)
    private String policyType;

    @Column(name = "premium_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal premiumAmount;

    @Column(name = "billing_frequency", nullable = false, length = 10)
    private String billingFrequency;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "status", nullable = false, length = 12)
    private String status;

    @Generated(event = EventType.INSERT)
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Generated(event = { EventType.INSERT, EventType.UPDATE })
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Policy() {
        // for JPA
    }

    /** A new policy starts PENDING (§4.7). */
    public Policy(long customerId, PolicyType policyType, BigDecimal premiumAmount, BillingFrequency billingFrequency,
            LocalDate startDate, LocalDate endDate) {
        this.customerId = customerId;
        this.policyType = policyType.name();
        this.premiumAmount = premiumAmount;
        this.billingFrequency = billingFrequency.name();
        this.startDate = startDate;
        this.endDate = endDate;
        this.status = PolicyStatus.PENDING.name();
    }

    /** The current status, or empty if the stored value is not a known status. */
    public Optional<PolicyStatus> currentStatus() {
        return PolicyStatus.fromStored(this.status);
    }

    /**
     * Moves to {@code target}. The caller has already checked the transition with
     * {@link PolicyStatus#canTransitionTo}.
     */
    public void changeStatus(PolicyStatus target) {
        this.status = target.name();
    }

    public Long getPolicyId() {
        return this.policyId;
    }

    public String getPolicyNumber() {
        return this.policyNumber;
    }

    public Long getCustomerId() {
        return this.customerId;
    }

    public String getPolicyType() {
        return this.policyType;
    }

    public BigDecimal getPremiumAmount() {
        return this.premiumAmount;
    }

    public String getBillingFrequency() {
        return this.billingFrequency;
    }

    public LocalDate getStartDate() {
        return this.startDate;
    }

    public LocalDate getEndDate() {
        return this.endDate;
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

    public Instant getDeletedAt() {
        return this.deletedAt;
    }
}
