package com.nexus.datalake.customer.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import com.nexus.datalake.customer.domain.Customer;
import com.nexus.datalake.customer.domain.CustomerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private CustomerRepository repository;

    private CustomerService service;

    @BeforeEach
    void setUp() {
        this.repository = mock(CustomerRepository.class);
        when(this.repository.saveAndFlush(any(Customer.class))).thenAnswer(invocation -> invocation.getArgument(0));
        this.service = new CustomerService(this.repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createCopiesEveryField() {
        NewCustomer data = new NewCustomer("Ada", "Lovelace", "ada@example.com", "+1 555 0100",
                LocalDate.of(1990, 12, 10), "12 Main St", "Springfield", "US", LocalDate.of(2026, 12, 1));

        Customer customer = this.service.create(data);

        assertThat(customer.getFirstName()).isEqualTo("Ada");
        assertThat(customer.getLastName()).isEqualTo("Lovelace");
        assertThat(customer.getEmail()).isEqualTo("ada@example.com");
        assertThat(customer.getPhone()).isEqualTo("+1 555 0100");
        assertThat(customer.getDateOfBirth()).isEqualTo(LocalDate.of(1990, 12, 10));
        assertThat(customer.getAddressLine()).isEqualTo("12 Main St");
        assertThat(customer.getCity()).isEqualTo("Springfield");
        assertThat(customer.getCountryCode()).isEqualTo("US");
        assertThat(customer.getRegistrationDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(customer.isDeleted()).isFalse();
    }

    @Test
    void createKeepsAMalformedEmailBecauseV1DoesNotValidateItsFormat() {
        NewCustomer data = new NewCustomer("Bob", "Smith", " BOB@@Example ", null, null, null, null, null,
                LocalDate.of(2026, 12, 1));

        assertThat(this.service.create(data).getEmail()).isEqualTo(" BOB@@Example ");
    }

    @Test
    void updateChangesOnlyTheFieldsThatAreSet() {
        Customer existing = existingCustomer();
        when(this.repository.findByCustomerIdAndDeletedAtIsNull(7L)).thenReturn(Optional.of(existing));

        Customer updated = this.service.update(7L,
                new CustomerChanges(null, null, "new@example.com", null, null, "1 New Rd", null, null));

        assertThat(updated.getEmail()).isEqualTo("new@example.com");
        assertThat(updated.getAddressLine()).isEqualTo("1 New Rd");
        assertThat(updated.getFirstName()).isEqualTo("Ada");
        assertThat(updated.getCity()).isEqualTo("London");
        assertThat(updated.getCountryCode()).isEqualTo("GB");
    }

    @Test
    void getAndUpdateOfAMissingOrDeletedCustomerAre404() {
        when(this.repository.findByCustomerIdAndDeletedAtIsNull(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> this.service.get(9L)).isInstanceOfSatisfying(CustomerNotFoundException.class,
                exception -> assertThat(exception.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> this.service.update(9L, new CustomerChanges(null, null, null, null, null, null,
                null, null))).isInstanceOf(CustomerNotFoundException.class);
        verify(this.repository, never()).saveAndFlush(any());
    }

    @Test
    void deleteIsSoftAndIdempotent() {
        Customer existing = existingCustomer();
        when(this.repository.findById(7L)).thenReturn(Optional.of(existing));

        this.service.delete(7L);
        assertThat(existing.getDeletedAt()).isEqualTo(NOW);

        Customer deletedEarlier = existingCustomer();
        deletedEarlier.markDeleted(NOW.minusSeconds(3600));
        when(this.repository.findById(8L)).thenReturn(Optional.of(deletedEarlier));
        this.service.delete(8L);
        assertThat(deletedEarlier.getDeletedAt()).isEqualTo(NOW.minusSeconds(3600));
    }

    @Test
    void deleteOfAnUnknownCustomerIs404() {
        when(this.repository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> this.service.delete(404L)).isInstanceOf(CustomerNotFoundException.class);
    }

    private static Customer existingCustomer() {
        Customer customer = new Customer("Ada", "Lovelace", "ada@example.com", LocalDate.of(2026, 1, 2));
        customer.setCity("London");
        customer.setCountryCode("GB");
        return customer;
    }
}
