package com.nexus.datalake.claims.domain;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Optional;

import org.bson.Document;

import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

/**
 * Data access for claims. MongoDB has no triggers, so this class maintains
 * {@code updated_at} on every write (§4.1, §5.1).
 *
 * <p>Status changes are single atomic {@code findAndModify} calls, conditional on the status
 * the caller saw: if another request changed it in between, nothing is written and the
 * caller gets empty. That gives the same "exactly one wins" guarantee as the row locks in
 * the PostgreSQL services, without adding a version field to the documents.
 */
@Component
public class ClaimStore {

    static final String COUNTERS = "counters";

    private final MongoTemplate mongo;

    public ClaimStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public Claim insert(Claim claim) {
        return this.mongo.insert(claim);
    }

    public Optional<Claim> findByClaimId(String claimId) {
        return Optional.ofNullable(this.mongo.findOne(query(where("claim_id").is(claimId)), Claim.class));
    }

    /**
     * Next number of the per-year sequence behind {@code CLM-<year>-<number>}, from an atomic
     * upsert-and-increment on a {@code counters} document.
     */
    public long nextClaimNumber(Instant now) {
        int year = now.atZone(ZoneOffset.UTC).getYear();
        Document counter = this.mongo.findAndModify(query(where("_id").is("claim_id:" + year)),
                new Update().inc("seq", 1L), FindAndModifyOptions.options().upsert(true).returnNew(true),
                Document.class, COUNTERS);
        return ((Number) counter.get("seq")).longValue();
    }

    /**
     * Moves the claim from {@code from} to {@code to} if, and only if, it is still in
     * {@code from}; appends to {@code status_history} and sets {@code updated_at}.
     * {@code extra} carries the transition's own fields (adjuster, approved amount).
     *
     * @return the updated claim, or empty if the claim was not in {@code from} any more
     */
    public Optional<Claim> transition(String claimId, ClaimStatus from, ClaimStatus to, Instant at, Update extra) {
        Update update = extra
                .set("status", to.name())
                .set("updated_at", Date.from(at))
                .push("status_history", new Document("status", to.name()).append("at", Date.from(at)));
        return Optional.ofNullable(this.mongo.findAndModify(
                query(where("claim_id").is(claimId).and("status").is(from.name())), update,
                FindAndModifyOptions.options().returnNew(true), Claim.class));
    }
}
