package com.nexus.datalake.claims.domain;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Claim lifecycle (spec §4.5): {@code SUBMITTED → UNDER_REVIEW → (APPROVED → PAID) | REJECTED}.
 * PAID and REJECTED are final.
 */
public enum ClaimStatus {

    SUBMITTED,
    UNDER_REVIEW,
    APPROVED,
    REJECTED,
    PAID;

    private Set<ClaimStatus> next() {
        return switch (this) {
            case SUBMITTED -> EnumSet.of(UNDER_REVIEW);
            case UNDER_REVIEW -> EnumSet.of(APPROVED, REJECTED);
            case APPROVED -> EnumSet.of(PAID);
            case REJECTED, PAID -> EnumSet.noneOf(ClaimStatus.class);
        };
    }

    public boolean canTransitionTo(ClaimStatus target) {
        return next().contains(target);
    }

    /** Parses a stored value; empty for values outside the enum (legacy-path documents). */
    public static Optional<ClaimStatus> fromStored(String value) {
        for (ClaimStatus status : values()) {
            if (status.name().equals(value)) {
                return Optional.of(status);
            }
        }
        return Optional.empty();
    }
}
