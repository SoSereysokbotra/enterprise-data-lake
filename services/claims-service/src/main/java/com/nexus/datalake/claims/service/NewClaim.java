package com.nexus.datalake.claims.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.nexus.datalake.claims.domain.Claim.ClaimDocument;

/** Data for a new claim, already validated by the API layer. */
public record NewClaim(long customerId, long policyId, String claimType, LocalDate incidentDate,
        BigDecimal claimAmount, List<ClaimDocument> documents) {
}
