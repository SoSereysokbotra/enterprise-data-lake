package com.nexus.datalake.customer.domain;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    /**
     * A customer that has not been soft-deleted. Deleted customers no longer exist as far
     * as the API is concerned, but their rows stay for extraction (ADR-011).
     */
    Optional<Customer> findByCustomerIdAndDeletedAtIsNull(Long customerId);
}
