package com.nexus.datalake.customer.service;

import java.time.LocalDate;

/**
 * A partial update. A {@code null} field means "leave unchanged"; v1 cannot clear an
 * optional field.
 */
public record CustomerChanges(String firstName, String lastName, String email, String phone, LocalDate dateOfBirth,
        String addressLine, String city, String countryCode) {
}
