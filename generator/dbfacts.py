"""Reads the facts the realism check needs from the source databases, read-only.

Uses the ``<db>_extract`` / ``claims_extract`` roles. Rows stream through server-side
cursors, and payments are reduced to collected instalments only, so a medium dataset
(millions of payments) does not need to fit in memory as full rows.
"""

from __future__ import annotations

from datetime import date

from generator.report import CLOSED, ClaimFact, Facts, PolicyFact
from generator.sources import (
    CLAIMS_DB,
    CUSTOMER_DB,
    PAYMENT_DB,
    POLICY_DB,
    mongo_client,
)

BATCH = 50_000


def load_facts(as_of: date) -> Facts:
    facts = Facts(as_of)
    with CUSTOMER_DB.connect("extract") as conn, conn.cursor(name="customers") as cur:
        cur.itersize = BATCH
        cur.execute("SELECT customer_id, date_of_birth, country_code FROM customers")
        for customer_id, dob, country in cur:
            facts.customers[customer_id] = (dob, country.strip() if country else None)
    facts.counts["customers"] = len(facts.customers)

    with POLICY_DB.connect("extract") as conn, conn.cursor(name="policies") as cur:
        cur.itersize = BATCH
        cur.execute(
            "SELECT policy_id, customer_id, policy_type, billing_frequency, premium_amount, start_date, "
            "end_date, status, updated_at FROM policies"
        )
        for row in cur:
            facts.policies.append(PolicyFact(row[0], row[1], row[2], row[3], float(row[4]), *row[5:]))
    facts.counts["policies"] = len(facts.policies)

    with PAYMENT_DB.connect("extract") as conn:
        facts.counts["payments"] = conn.execute("SELECT count(*) FROM payments").fetchone()[0]
        with conn.cursor(name="payments") as cur:
            cur.itersize = BATCH
            cur.execute(
                "SELECT due_date, (payment_date AT TIME ZONE 'UTC')::date, method FROM payments "
                "WHERE payment_date IS NOT NULL"
            )
            facts.collected.extend(cur)

    with mongo_client("extract") as client:
        claims = client[CLAIMS_DB]["claims"]
        projection = {
            "_id": 0,
            "policy_id": 1,
            "claim_type": 1,
            "claim_amount": 1,
            "status": 1,
            "filed_at": 1,
            "status_history": 1,
        }
        for doc in claims.find({}, projection, batch_size=BATCH):
            closed = next((h["at"] for h in doc.get("status_history", []) if h.get("status") in CLOSED), None)
            facts.claims.append(
                ClaimFact(
                    int(doc["policy_id"]),
                    doc["claim_type"],
                    float(doc["claim_amount"].to_decimal()),
                    doc["status"],
                    doc["filed_at"],
                    closed,
                )
            )
    facts.counts["claims"] = len(facts.claims)
    return facts
