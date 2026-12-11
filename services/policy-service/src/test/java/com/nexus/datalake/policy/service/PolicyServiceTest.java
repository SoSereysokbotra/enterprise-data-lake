package com.nexus.datalake.policy.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import com.nexus.datalake.policy.domain.BillingFrequency;
import com.nexus.datalake.policy.domain.Policy;
import com.nexus.datalake.policy.domain.PolicyRepository;
import com.nexus.datalake.policy.domain.PolicyStatus;
import com.nexus.datalake.policy.domain.PolicyType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PolicyServiceTest {

    /** "Today" for every test: 2026-12-11 (UTC). */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-11T10:00:00Z"), ZoneOffset.UTC);

    private PolicyRepository repository;

    private PolicyService service;

    @BeforeEach
    void setUp() {
        this.repository = mock(PolicyRepository.class);
        when(this.repository.saveAndFlush(any(Policy.class))).thenAnswer(invocation -> invocation.getArgument(0));
        this.service = new PolicyService(this.repository, CLOCK);
    }

    @Test
    void newPolicyStartsPending() {
        Policy policy = this.service.create(new NewPolicy(42L, PolicyType.HOME, new BigDecimal("120.50"),
                BillingFrequency.MONTHLY, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31)));

        assertThat(policy.getStatus()).isEqualTo("PENDING");
        assertThat(policy.getCustomerId()).isEqualTo(42L);
        assertThat(policy.getPolicyType()).isEqualTo("HOME");
        assertThat(policy.getBillingFrequency()).isEqualTo("MONTHLY");
        assertThat(policy.getPremiumAmount()).isEqualByComparingTo("120.50");
    }

    @Test
    void activateThenLapse() {
        Policy policy = stored(7L, PolicyStatus.PENDING, LocalDate.of(2027, 12, 31));

        assertThat(this.service.activate(7L).getStatus()).isEqualTo("ACTIVE");
        assertThat(this.service.lapse(7L).getStatus()).isEqualTo("LAPSED");
        assertThat(policy.getStatus()).isEqualTo("LAPSED");
    }

    @Test
    void activeCanBeCancelled() {
        stored(7L, PolicyStatus.ACTIVE, LocalDate.of(2027, 12, 31));

        assertThat(this.service.cancel(7L).getStatus()).isEqualTo("CANCELLED");
    }

    @Test
    void forbiddenTransitionIs409AndChangesNothing() {
        Policy policy = stored(7L, PolicyStatus.PENDING, LocalDate.of(2027, 12, 31));

        assertThatThrownBy(() -> this.service.lapse(7L)).isInstanceOfSatisfying(PolicyStateException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(e.getMessage()).isEqualTo("Policy 7 cannot move from PENDING to LAPSED");
        });
        assertThatThrownBy(() -> this.service.cancel(7L)).isInstanceOf(PolicyStateException.class);
        assertThat(policy.getStatus()).isEqualTo("PENDING");
        verify(this.repository, never()).saveAndFlush(any());
    }

    @Test
    void finalStatusesCannotChange() {
        stored(7L, PolicyStatus.CANCELLED, LocalDate.of(2027, 12, 31));

        assertThatThrownBy(() -> this.service.activate(7L)).isInstanceOf(PolicyStateException.class);
    }

    @Test
    void expiresOnlyAfterTheEndDate() {
        stored(7L, PolicyStatus.ACTIVE, LocalDate.of(2026, 12, 11));   // last covered day is today
        assertThatThrownBy(() -> this.service.expire(7L))
                .isInstanceOf(PolicyStateException.class)
                .hasMessageContaining("cannot expire before its end date 2026-12-11 has passed");

        stored(8L, PolicyStatus.ACTIVE, LocalDate.of(2026, 12, 10));   // ended yesterday
        assertThat(this.service.expire(8L).getStatus()).isEqualTo("EXPIRED");
    }

    @Test
    void pendingPolicyCannotExpireEvenAfterItsEndDate() {
        stored(7L, PolicyStatus.PENDING, LocalDate.of(2026, 1, 1));

        assertThatThrownBy(() -> this.service.expire(7L)).hasMessageContaining("from PENDING to EXPIRED");
    }

    @Test
    void legacyRowWithUnknownStatusIs409NotA500() {
        Policy policy = stored(7L, PolicyStatus.ACTIVE, LocalDate.of(2027, 12, 31));
        ReflectionTestUtils.setField(policy, "status", "SUSPENDED");

        assertThatThrownBy(() -> this.service.lapse(7L))
                .isInstanceOf(PolicyStateException.class)
                .hasMessage("Policy 7 has an unrecognised status 'SUSPENDED'");
    }

    @Test
    void unknownPolicyIs404() {
        when(this.repository.findActiveForUpdate(9L)).thenReturn(Optional.empty());
        when(this.repository.findByPolicyIdAndDeletedAtIsNull(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> this.service.activate(9L)).isInstanceOf(PolicyNotFoundException.class);
        assertThatThrownBy(() -> this.service.get(9L)).isInstanceOf(PolicyNotFoundException.class);
    }

    private Policy stored(long id, PolicyStatus status, LocalDate endDate) {
        Policy policy = new Policy(1L, PolicyType.AUTO, new BigDecimal("50.00"), BillingFrequency.MONTHLY,
                LocalDate.of(2026, 1, 1), endDate);
        ReflectionTestUtils.setField(policy, "policyId", id);
        policy.changeStatus(status);
        when(this.repository.findActiveForUpdate(id)).thenReturn(Optional.of(policy));
        return policy;
    }
}
