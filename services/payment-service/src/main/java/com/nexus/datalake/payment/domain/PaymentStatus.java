package com.nexus.datalake.payment.domain;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Payment lifecycle (spec §4.4, §4.7):
 * <pre>
 * PENDING → COMPLETED → REFUNDED
 *    └────→ FAILED ──→ COMPLETED   (a retried collection succeeds)
 * </pre>
 * A payment is never completed twice, and only a completed payment can be refunded.
 */
public enum PaymentStatus {

    PENDING,
    COMPLETED,
    FAILED,
    REFUNDED;

    private Set<PaymentStatus> next() {
        return switch (this) {
            case PENDING -> EnumSet.of(COMPLETED, FAILED);
            case FAILED -> EnumSet.of(COMPLETED);
            case COMPLETED -> EnumSet.of(REFUNDED);
            case REFUNDED -> EnumSet.noneOf(PaymentStatus.class);
        };
    }

    public boolean canTransitionTo(PaymentStatus target) {
        return next().contains(target);
    }

    /** Parses a stored value; empty for values outside the enum (legacy-path rows). */
    public static Optional<PaymentStatus> fromStored(String value) {
        for (PaymentStatus status : values()) {
            if (status.name().equals(value)) {
                return Optional.of(status);
            }
        }
        return Optional.empty();
    }
}
