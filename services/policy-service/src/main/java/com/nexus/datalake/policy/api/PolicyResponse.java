package com.nexus.datalake.policy.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.nexus.datalake.policy.domain.Policy;

/**
 * A policy as stored. Enum-like fields are returned as stored strings, so a legacy row with
 * an out-of-enum value can still be read (POL-003).
 */
public record PolicyResponse(long policyId, String policyNumber, long customerId, String policyType,
        BigDecimal premiumAmount, String billingFrequency, LocalDate startDate, LocalDate endDate, String status,
        Instant createdAt, Instant updatedAt) {

    static PolicyResponse from(Policy policy) {
        return new PolicyResponse(policy.getPolicyId(), policy.getPolicyNumber(), policy.getCustomerId(),
                policy.getPolicyType(), policy.getPremiumAmount(), policy.getBillingFrequency(),
                policy.getStartDate(), policy.getEndDate(), policy.getStatus(), policy.getCreatedAt(),
                policy.getUpdatedAt());
    }
}
