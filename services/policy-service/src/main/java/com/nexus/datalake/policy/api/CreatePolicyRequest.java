package com.nexus.datalake.policy.api;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.nexus.datalake.policy.domain.BillingFrequency;
import com.nexus.datalake.policy.domain.PolicyType;
import com.nexus.datalake.policy.service.NewPolicy;

/**
 * Body of {@code POST /v1/policies}. Rules from §4.7: premium &gt; 0, and
 * {@code endDate ≥ startDate}. {@code customerId} is NOT checked against customer-service:
 * services do not call each other (§4.7), so orphans are possible and handled in the lake.
 */
public record CreatePolicyRequest(
        @NotNull @Positive Long customerId,
        @NotNull PolicyType policyType,
        @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 10, fraction = 2)
        BigDecimal premiumAmount,
        @NotNull BillingFrequency billingFrequency,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate) {

    /** Reported as {@code endDateOnOrAfterStartDate} in the problem's {@code errors}. */
    @JsonIgnore
    @AssertTrue(message = "endDate must be on or after startDate")
    public boolean isEndDateOnOrAfterStartDate() {
        return this.startDate == null || this.endDate == null || !this.endDate.isBefore(this.startDate);
    }

    NewPolicy toNewPolicy() {
        return new NewPolicy(this.customerId, this.policyType, this.premiumAmount, this.billingFrequency,
                this.startDate, this.endDate);
    }
}
