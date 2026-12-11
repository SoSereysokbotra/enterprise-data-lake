package com.nexus.datalake.customer.service;

import java.time.LocalDate;

/**
 * Data for a new customer, already validated by the API layer.
 */
public record NewCustomer(String firstName, String lastName, String email, String phone, LocalDate dateOfBirth,
        String addressLine, String city, String countryCode, LocalDate registrationDate) {
}
