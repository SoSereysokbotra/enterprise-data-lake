package com.nexus.datalake.policy.domain;

/** Allowed {@code billing_frequency} values (spec §4.3, DQ rule POL-003). */
public enum BillingFrequency {
    MONTHLY, QUARTERLY, ANNUAL
}
