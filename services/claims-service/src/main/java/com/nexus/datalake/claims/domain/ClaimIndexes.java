package com.nexus.datalake.claims.domain;

import org.bson.Document;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/**
 * Creates the claims indexes on startup (§4.5, §4.7: "Mongo indexes created on startup").
 * MongoDB's createIndex is idempotent, so this runs on every start. The service's own
 * {@code claims_app} user may create indexes (readWrite).
 *
 * <ul>
 * <li>{@code claim_id}, unique: the business key</li>
 * <li>{@code (updated_at, claim_id)}: incremental extraction (§5.1) and the keyset order of
 * the M2 extraction API, {@code (updatedAt, claimId)} (§4.5). Its prefix also serves
 * plain {@code updated_at} range queries.</li>
 * </ul>
 */
@Component
public class ClaimIndexes implements ApplicationRunner {

    private final MongoTemplate mongo;

    public ClaimIndexes(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void run(ApplicationArguments args) {
        var indexes = this.mongo.indexOps(Claim.class);
        indexes.createIndex(new Index().on("claim_id", Sort.Direction.ASC).unique().named("claim_id_unique"));
        indexes.createIndex(new CompoundIndexDefinition(new Document("updated_at", 1).append("claim_id", 1))
                .named("updated_at_claim_id"));
    }
}
