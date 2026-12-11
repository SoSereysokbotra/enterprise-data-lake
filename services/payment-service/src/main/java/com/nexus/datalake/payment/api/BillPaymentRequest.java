package com.nexus.datalake.payment.api;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Body of {@code POST /v1/payments}: bill one instalment. The currency is always USD
 * (ADR-013), so it is not part of the request. {@code policyId} and {@code customerId}
 * are not checked against the other services (§4.7).
 */
public record BillPaymentRequest(
        @NotNull @Positive Long policyId,
        @NotNull @Positive Long customerId,
        @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 10, fraction = 2) BigDecimal amount,
        @NotNull LocalDate dueDate) {
}
