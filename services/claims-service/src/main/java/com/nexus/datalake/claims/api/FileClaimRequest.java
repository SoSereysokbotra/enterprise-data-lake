package com.nexus.datalake.claims.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import com.nexus.datalake.claims.domain.Claim.ClaimDocument;
import com.nexus.datalake.claims.service.NewClaim;

/**
 * Body of {@code POST /v1/claims}. {@code claimType} depends on the policy type (§4.5), but
 * services do not call each other (§4.7), so only its form is checked here.
 */
public record FileClaimRequest(
        @NotNull @Positive Long customerId,
        @NotNull @Positive Long policyId,
        @NotBlank @Pattern(regexp = "[A-Z][A-Z_]{1,29}", message = "must be an upper-case code, e.g. COLLISION")
        String claimType,
        @NotNull LocalDate incidentDate,
        @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 10, fraction = 2)
        BigDecimal claimAmount,
        @Size(max = 20) List<@Valid DocumentRequest> documents) {

    public record DocumentRequest(@NotBlank @Size(max = 30) String type, @NotBlank @Size(max = 500) String uri) {
    }

    NewClaim toNewClaim() {
        List<ClaimDocument> docs = this.documents == null ? List.of()
                : this.documents.stream().map(d -> new ClaimDocument(d.type(), d.uri())).toList();
        return new NewClaim(this.customerId, this.policyId, this.claimType, this.incidentDate, this.claimAmount, docs);
    }
}
