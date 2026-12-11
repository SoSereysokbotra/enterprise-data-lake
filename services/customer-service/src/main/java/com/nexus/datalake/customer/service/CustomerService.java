package com.nexus.datalake.customer.service;

import java.time.Clock;
import java.time.Instant;
import java.util.function.Consumer;

import com.nexus.datalake.customer.domain.Customer;
import com.nexus.datalake.customer.domain.CustomerRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer use cases (spec §4.7). Business rules for v1: names and registration date are
 * required; email must be non-blank but its format is NOT checked (the documented v1
 * gap, §4.2, caught downstream by CUS-002). Deletes are soft (ADR-011).
 */
@Service
@Transactional
public class CustomerService {

    private final CustomerRepository repository;

    private final Clock clock;

    public CustomerService(CustomerRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public Customer create(NewCustomer data) {
        Customer customer = new Customer(data.firstName(), data.lastName(), data.email(), data.registrationDate());
        customer.setPhone(data.phone());
        customer.setDateOfBirth(data.dateOfBirth());
        customer.setAddressLine(data.addressLine());
        customer.setCity(data.city());
        customer.setCountryCode(data.countryCode());
        return this.repository.saveAndFlush(customer);
    }

    @Transactional(readOnly = true)
    public Customer get(long customerId) {
        return findActive(customerId);
    }

    public Customer update(long customerId, CustomerChanges changes) {
        Customer customer = findActive(customerId);
        apply(changes.firstName(), customer::setFirstName);
        apply(changes.lastName(), customer::setLastName);
        apply(changes.email(), customer::setEmail);
        apply(changes.phone(), customer::setPhone);
        apply(changes.dateOfBirth(), customer::setDateOfBirth);
        apply(changes.addressLine(), customer::setAddressLine);
        apply(changes.city(), customer::setCity);
        apply(changes.countryCode(), customer::setCountryCode);
        // Flush now, so the trigger-maintained updated_at is read back before returning.
        return this.repository.saveAndFlush(customer);
    }

    /**
     * Soft-deletes the customer. Deleting an already deleted customer is a no-op, so the
     * call is idempotent; an id that never existed is a 404.
     */
    public void delete(long customerId) {
        Customer customer = this.repository.findById(customerId)
                .orElseThrow(() -> new CustomerNotFoundException(customerId));
        customer.markDeleted(Instant.now(this.clock));
    }

    private Customer findActive(long customerId) {
        return this.repository.findByCustomerIdAndDeletedAtIsNull(customerId)
                .orElseThrow(() -> new CustomerNotFoundException(customerId));
    }

    private static <T> void apply(T value, Consumer<T> setter) {
        if (value != null) {
            setter.accept(value);
        }
    }
}
