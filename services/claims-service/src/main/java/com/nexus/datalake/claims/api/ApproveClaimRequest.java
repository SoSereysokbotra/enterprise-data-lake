package com.nexus.datalake.claims.api;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/**
 * Body of {@code POST /v1/claims/{claimId}/approve}. Must not exceed the claimed amount
 * (checked against the stored claim: 422).
 */
public record ApproveClaimRequest(
        @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 10, fraction = 2)
        BigDecimal approvedAmount) {
}
