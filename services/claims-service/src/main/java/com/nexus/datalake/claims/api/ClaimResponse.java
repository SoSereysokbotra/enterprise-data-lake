package com.nexus.datalake.claims.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.nexus.datalake.claims.domain.Claim;

/**
 * A claim as stored (known fields only). This is the write API's view; the M2 extraction
 * API returns the full raw document instead (§4.5).
 */
public record ClaimResponse(String claimId, Long customerId, Long policyId, String claimType, String incidentDate,
        Instant filedAt, BigDecimal claimAmount, BigDecimal approvedAmount, String status,
        List<StatusEntry> statusHistory, AdjusterView adjuster, List<DocumentView> documents, Instant updatedAt) {

    public record StatusEntry(String status, Instant at) {
    }

    public record AdjusterView(String id, String name) {
    }

    public record DocumentView(String type, String uri) {
    }

    static ClaimResponse from(Claim claim) {
        List<StatusEntry> history = claim.statusHistory() == null ? List.of()
                : claim.statusHistory().stream().map(h -> new StatusEntry(h.status(), h.at())).toList();
        List<DocumentView> docs = claim.documents() == null ? List.of()
                : claim.documents().stream().map(d -> new DocumentView(d.type(), d.uri())).toList();
        AdjusterView adjuster = claim.adjuster() == null ? null
                : new AdjusterView(claim.adjuster().id(), claim.adjuster().name());
        return new ClaimResponse(claim.claimId(), claim.customerId(), claim.policyId(), claim.claimType(),
                claim.incidentDate(), claim.filedAt(), claim.claimAmount(), claim.approvedAmount(), claim.status(),
                history, adjuster, docs, claim.updatedAt());
    }
}
