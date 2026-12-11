package com.nexus.datalake.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import com.nexus.datalake.payment.domain.Payment;
import com.nexus.datalake.payment.domain.PaymentMethod;
import com.nexus.datalake.payment.domain.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PaymentServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:15:30Z");

    private PaymentRepository repository;

    private PaymentService service;

    @BeforeEach
    void setUp() {
        this.repository = mock(PaymentRepository.class);
        when(this.repository.saveAndFlush(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));
        this.service = new PaymentService(this.repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void billingCreatesAPendingUsdPayment() {
        Payment payment = this.service.bill(7L, 42L, new BigDecimal("99.90"), LocalDate.of(2027, 1, 1));

        assertThat(payment.getStatus()).isEqualTo("PENDING");
        assertThat(payment.getCurrency()).isEqualTo("USD");
        assertThat(payment.getPaymentDate()).isNull();
        assertThat(payment.getMethod()).isNull();
    }

    @Test
    void completionSetsPaymentDateAndMethod() {
        stored(1L);

        Payment payment = this.service.complete(1L, PaymentMethod.CARD);

        assertThat(payment.getStatus()).isEqualTo("COMPLETED");
        assertThat(payment.getPaymentDate()).isEqualTo(NOW);
        assertThat(payment.getMethod()).isEqualTo("CARD");
    }

    @Test
    void paymentCannotBeCompletedTwice() {
        Payment payment = stored(1L);
        this.service.complete(1L, PaymentMethod.CARD);

        assertThatThrownBy(() -> this.service.complete(1L, PaymentMethod.DIRECT_DEBIT))
                .isInstanceOfSatisfying(PaymentStateException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getMessage()).isEqualTo("Payment 1 cannot move from COMPLETED to COMPLETED");
                });
        assertThat(payment.getMethod()).isEqualTo("CARD");
    }

    @Test
    void refundOnlyAfterCompletionAndKeepsPaymentDate() {
        Payment payment = stored(1L);
        assertThatThrownBy(() -> this.service.refund(1L)).hasMessageContaining("from PENDING to REFUNDED");

        this.service.complete(1L, PaymentMethod.BANK_TRANSFER);
        this.service.refund(1L);

        assertThat(payment.getStatus()).isEqualTo("REFUNDED");
        assertThat(payment.getPaymentDate()).isEqualTo(NOW);
    }

    @Test
    void failedPaymentCanBeCollectedLater() {
        Payment payment = stored(1L);

        this.service.fail(1L);
        assertThat(payment.getPaymentDate()).isNull();
        this.service.complete(1L, PaymentMethod.DIRECT_DEBIT);

        assertThat(payment.getStatus()).isEqualTo("COMPLETED");
        assertThat(this.service.get(1L)).isSameAs(payment);
    }

    @Test
    void unknownPaymentIs404AndUnknownStoredStatusIs409() {
        when(this.repository.findForUpdate(9L)).thenReturn(Optional.empty());
        when(this.repository.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> this.service.fail(9L)).isInstanceOf(PaymentNotFoundException.class);
        assertThatThrownBy(() -> this.service.get(9L)).isInstanceOf(PaymentNotFoundException.class);

        Payment legacy = stored(2L);
        ReflectionTestUtils.setField(legacy, "status", "CHARGEBACK");
        assertThatThrownBy(() -> this.service.refund(2L)).hasMessage("Payment 2 has an unrecognised status 'CHARGEBACK'");
    }

    private Payment stored(long id) {
        Payment payment = new Payment(7L, 42L, new BigDecimal("99.90"), LocalDate.of(2027, 1, 1));
        ReflectionTestUtils.setField(payment, "paymentId", id);
        when(this.repository.findForUpdate(id)).thenReturn(Optional.of(payment));
        when(this.repository.findById(id)).thenReturn(Optional.of(payment));
        return payment;
    }
}
