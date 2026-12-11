package com.nexus.datalake.payment.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.nexus.datalake.payment.domain.Payment;

public record PaymentResponse(long paymentId, long policyId, long customerId, BigDecimal amount, String currency,
        LocalDate dueDate, Instant paymentDate, String method, String status, Instant createdAt, Instant updatedAt) {

    static PaymentResponse from(Payment payment) {
        return new PaymentResponse(payment.getPaymentId(), payment.getPolicyId(), payment.getCustomerId(),
                payment.getAmount(), payment.getCurrency(), payment.getDueDate(), payment.getPaymentDate(),
                payment.getMethod(), payment.getStatus(), payment.getCreatedAt(), payment.getUpdatedAt());
    }
}
