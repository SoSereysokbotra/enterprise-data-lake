package com.nexus.datalake.payment.api;

import jakarta.validation.constraints.NotNull;

import com.nexus.datalake.payment.domain.PaymentMethod;

/** Body of {@code POST /v1/payments/{id}/complete}: how the instalment was paid. */
public record CompletePaymentRequest(@NotNull PaymentMethod method) {
}
