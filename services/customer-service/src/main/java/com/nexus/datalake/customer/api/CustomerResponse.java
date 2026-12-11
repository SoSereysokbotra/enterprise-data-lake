package com.nexus.datalake.customer.api;

import java.time.Instant;
import java.time.LocalDate;

import com.nexus.datalake.customer.domain.Customer;

public record CustomerResponse(long customerId, String firstName, String lastName, String email, String phone,
        LocalDate dateOfBirth, String addressLine, String city, String countryCode, LocalDate registrationDate,
        Instant createdAt, Instant updatedAt) {

    static CustomerResponse from(Customer customer) {
        return new CustomerResponse(customer.getCustomerId(), customer.getFirstName(), customer.getLastName(),
                customer.getEmail(), customer.getPhone(), customer.getDateOfBirth(), customer.getAddressLine(),
                customer.getCity(), customer.getCountryCode(), customer.getRegistrationDate(),
                customer.getCreatedAt(), customer.getUpdatedAt());
    }
}
