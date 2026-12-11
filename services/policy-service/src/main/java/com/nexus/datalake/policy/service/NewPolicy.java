package com.nexus.datalake.policy.service;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.nexus.datalake.policy.domain.BillingFrequency;
import com.nexus.datalake.policy.domain.PolicyType;

/**
 * Data for a new policy, already validated by the API layer.
 */
public record NewPolicy(long customerId, PolicyType policyType, BigDecimal premiumAmount,
        BillingFrequency billingFrequency, LocalDate startDate, LocalDate endDate) {
}
