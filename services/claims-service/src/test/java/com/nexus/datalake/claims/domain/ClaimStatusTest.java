package com.nexus.datalake.claims.domain;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Every (from, to) pair of the claim lifecycle in spec §4.5: exactly four are allowed. */
class ClaimStatusTest {

    private static final Set<String> ALLOWED = Set.of(
            "SUBMITTED->UNDER_REVIEW", "UNDER_REVIEW->APPROVED", "UNDER_REVIEW->REJECTED", "APPROVED->PAID");

    @ParameterizedTest
    @EnumSource(ClaimStatus.class)
    void onlyTheSpecifiedTransitionsAreAllowed(ClaimStatus from) {
        for (ClaimStatus to : ClaimStatus.values()) {
            assertThat(from.canTransitionTo(to))
                    .as("%s -> %s", from, to)
                    .isEqualTo(ALLOWED.contains(from + "->" + to));
        }
    }

    @Test
    void parsesStoredValues() {
        assertThat(ClaimStatus.fromStored("UNDER_REVIEW")).contains(ClaimStatus.UNDER_REVIEW);
        assertThat(ClaimStatus.fromStored("ESCALATED")).isEmpty();
    }
}
