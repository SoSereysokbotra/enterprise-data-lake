package com.nexus.datalake.policy.domain;

import java.util.Set;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every (from, to) pair of the lifecycle in spec §4.7: exactly four transitions are allowed.
 */
class PolicyStatusTest {

    private static final Set<String> ALLOWED = Set.of(
            "PENDING->ACTIVE", "ACTIVE->LAPSED", "ACTIVE->CANCELLED", "ACTIVE->EXPIRED");

    @ParameterizedTest
    @EnumSource(PolicyStatus.class)
    void onlyTheSpecifiedTransitionsAreAllowed(PolicyStatus from) {
        for (PolicyStatus to : PolicyStatus.values()) {
            assertThat(from.canTransitionTo(to))
                    .as("%s -> %s", from, to)
                    .isEqualTo(ALLOWED.contains(from + "->" + to));
        }
    }

    @Test
    void parsesStoredValuesAndRejectsUnknownOnes() {
        assertThat(PolicyStatus.fromStored("ACTIVE")).contains(PolicyStatus.ACTIVE);
        assertThat(PolicyStatus.fromStored("active")).isEmpty();
        assertThat(PolicyStatus.fromStored("SUSPENDED")).isEmpty();
        assertThat(PolicyStatus.fromStored(null)).isEmpty();
    }
}
