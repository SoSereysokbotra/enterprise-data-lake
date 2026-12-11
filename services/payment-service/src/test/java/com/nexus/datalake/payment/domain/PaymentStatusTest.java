package com.nexus.datalake.payment.domain;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Every (from, to) pair of the payment lifecycle: exactly four transitions are allowed. */
class PaymentStatusTest {

    private static final Set<String> ALLOWED = Set.of(
            "PENDING->COMPLETED", "PENDING->FAILED", "FAILED->COMPLETED", "COMPLETED->REFUNDED");

    @ParameterizedTest
    @EnumSource(PaymentStatus.class)
    void onlyTheSpecifiedTransitionsAreAllowed(PaymentStatus from) {
        for (PaymentStatus to : PaymentStatus.values()) {
            assertThat(from.canTransitionTo(to))
                    .as("%s -> %s", from, to)
                    .isEqualTo(ALLOWED.contains(from + "->" + to));
        }
    }

    @Test
    void completedCannotBeCompletedAgain() {
        assertThat(PaymentStatus.COMPLETED.canTransitionTo(PaymentStatus.COMPLETED)).isFalse();
    }

    @Test
    void parsesStoredValues() {
        assertThat(PaymentStatus.fromStored("FAILED")).contains(PaymentStatus.FAILED);
        assertThat(PaymentStatus.fromStored("CHARGEBACK")).isEmpty();
    }
}
