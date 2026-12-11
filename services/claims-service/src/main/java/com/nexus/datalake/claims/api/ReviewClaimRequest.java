package com.nexus.datalake.claims.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /v1/claims/{claimId}/review}: the adjuster taking the claim. */
public record ReviewClaimRequest(@NotBlank @Size(max = 30) String adjusterId,
        @NotBlank @Size(max = 100) String adjusterName) {
}
