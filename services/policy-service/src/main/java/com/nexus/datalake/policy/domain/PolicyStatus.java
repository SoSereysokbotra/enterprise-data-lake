package com.nexus.datalake.policy.domain;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Policy lifecycle (spec §4.7): {@code PENDING → ACTIVE → LAPSED / CANCELLED / EXPIRED}.
 * LAPSED, CANCELLED and EXPIRED are final. A PENDING policy can only be activated.
 */
public enum PolicyStatus {

    PENDING,
    ACTIVE,
    LAPSED,
    CANCELLED,
    EXPIRED;

    private Set<PolicyStatus> next() {
        return switch (this) {
            case PENDING -> EnumSet.of(ACTIVE);
            case ACTIVE -> EnumSet.of(LAPSED, CANCELLED, EXPIRED);
            case LAPSED, CANCELLED, EXPIRED -> EnumSet.noneOf(PolicyStatus.class);
        };
    }

    public boolean canTransitionTo(PolicyStatus target) {
        return next().contains(target);
    }

    /**
     * Parses a stored value. Rows written by the legacy import path may hold values outside
     * the enum (the POL-003 defect), so this returns empty instead of throwing.
     */
    public static Optional<PolicyStatus> fromStored(String value) {
        for (PolicyStatus status : values()) {
            if (status.name().equals(value)) {
                return Optional.of(status);
            }
        }
        return Optional.empty();
    }
}
