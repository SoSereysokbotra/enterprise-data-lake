package com.nexus.datalake.claims.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.bson.types.ObjectId;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

/**
 * A document of {@code claims_db.claims} (spec §4.5). Field names are the stored
 * snake_case names of the contract.
 *
 * <p>Only the fields the service knows are mapped. Documents can carry more (schema drift is
 * expected, §4.5, §11), so the service never replaces a whole document: changes are
 * targeted {@code $set}/{@code $push} updates in {@link ClaimStore}, which keep unknown
 * fields intact.
 *
 * <p>Money is stored as {@code Decimal128} ({@code NumberDecimal}), never as a double or a
 * string; {@code incident_date} is a calendar date stored as an ISO string
 * ({@code yyyy-MM-dd}), as in the contract.
 *
 * @param id              MongoDB {@code _id}
 * @param claimId         business key, e.g. {@code CLM-2026-004512}
 * @param incidentDate    ISO date string; legacy documents may hold anything
 * @param status          stored string; legacy documents may hold values outside {@link ClaimStatus}
 */
@Document("claims")
public record Claim(
        @Id ObjectId id,
        @Field("claim_id") String claimId,
        @Field("customer_id") Long customerId,
        @Field("policy_id") Long policyId,
        @Field("claim_type") String claimType,
        @Field("incident_date") String incidentDate,
        @Field("filed_at") Instant filedAt,
        @Field(name = "claim_amount", targetType = FieldType.DECIMAL128) BigDecimal claimAmount,
        @Field(name = "approved_amount", targetType = FieldType.DECIMAL128) BigDecimal approvedAmount,
        @Field("status") String status,
        @Field("status_history") List<StatusChange> statusHistory,
        @Field("adjuster") Adjuster adjuster,
        @Field("documents") List<ClaimDocument> documents,
        @Field("updated_at") Instant updatedAt) {

    /** One entry of {@code status_history}: appended on every transition (§4.7). */
    public record StatusChange(@Field("status") String status, @Field("at") Instant at) {
    }

    /** The adjuster assigned when the claim goes under review. */
    public record Adjuster(@Field("id") String id, @Field("name") String name) {
    }

    /** A supporting document, e.g. {@code {"type": "PHOTO", "uri": "..."}}. */
    public record ClaimDocument(@Field("type") String type, @Field("uri") String uri) {
    }
}
