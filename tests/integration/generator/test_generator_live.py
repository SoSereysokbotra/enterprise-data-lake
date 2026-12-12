"""The generator against the running source systems (spec §4.6.8).

Needs the `apps` profile (databases and services):
    docker compose --profile apps up -d --wait
    uv run pytest -m integration tests/integration/generator

Non-destructive for existing data: the legacy-path test writes inside the writer's open
transactions and leaves without committing (it only consumes identity values). The
simulate test sends a little real API traffic, as `generator simulate` does.
"""

from __future__ import annotations

from datetime import date

import httpx
import psycopg
import pytest
from bson import Decimal128, Int64

from generator.legacy import LegacyWriter
from generator.profile import load_profile
from generator.simulate import Simulator
from generator.sources import CUSTOMER_DB, ServiceUrls, load_env, mongo_client
from generator.world import WorldBuilder

pytestmark = pytest.mark.integration

AS_OF = date(2026, 12, 11)


@pytest.fixture(scope="module", autouse=True)
def env():
    load_env()
    try:
        CUSTOMER_DB.connect("extract").close()
    except psycopg.OperationalError as exc:
        pytest.fail(
            f"source databases not reachable; start them with: docker compose --profile apps up -d --wait ({exc})"
        )


def test_legacy_path_writes_the_contract_and_rolls_back_unless_committed():
    profile = load_profile("default")
    with LegacyWriter() as writer:
        builder = WorldBuilder(profile, seed=99, as_of=AS_OF, ids=writer.ids)
        bundles = list(builder.bundles(40))
        writer.add_all(bundles)
        writer.flush()
        customer_ids = [b.customer.customer_id for b in bundles]
        claims = [c for b in bundles for c in b.claims]
        assert writer.counts["customers"] == 40

        # Visible inside the import's own transaction, with the generated values.
        row = (
            writer.write["customer"]
            .execute("SELECT email, created_at, updated_at FROM customers WHERE customer_id = %s", (customer_ids[0],))
            .fetchone()
        )
        first = bundles[0].customer
        assert row == (first.email, first.created_at, first.updated_at)
        policy_count = (
            writer.write["policy"]
            .execute("SELECT count(*) FROM policies WHERE customer_id = ANY(%s)", (customer_ids,))
            .fetchone()[0]
        )
        assert policy_count == sum(1 for b in bundles for p in b.policies if p.customer_id in customer_ids)

        # Claims are stored with the BSON types claims-service uses (§4.5).
        if claims:
            doc = writer.claims.find_one({"claim_id": claims[0].claim_id})
            assert isinstance(doc["customer_id"], Int64) and isinstance(doc["policy_id"], Int64)
            assert isinstance(doc["claim_amount"], Decimal128)
            assert "_class" not in doc

    # Left without commit(): nothing remains.
    with CUSTOMER_DB.connect("extract") as conn:
        assert (
            conn.execute("SELECT count(*) FROM customers WHERE customer_id = ANY(%s)", (customer_ids,)).fetchone()[0]
            == 0
        )
    with mongo_client("extract") as client:
        assert client["claims_db"]["claims"].count_documents({"claim_id": {"$in": [c.claim_id for c in claims]}}) == 0


def test_reserved_identities_are_never_handed_out_by_the_database_again():
    with LegacyWriter() as writer:
        reserved = writer.ids.customer_id()
    with CUSTOMER_DB.connect("app") as conn:
        conn.execute("SAVEPOINT s")
        next_value = conn.execute("SELECT nextval(pg_get_serial_sequence('customers', 'customer_id'))").fetchone()[0]
        conn.rollback()
    assert next_value > reserved


def test_simulate_drives_the_apis_and_invalid_operations_are_rejected():
    urls = ServiceUrls.from_env()
    try:
        httpx.get(f"{urls.customer}/actuator/health", timeout=3).raise_for_status()
    except httpx.HTTPError as exc:
        pytest.fail(
            f"customer-service not reachable; start it with: docker compose --profile apps up -d --wait ({exc})"
        )
    simulator = Simulator(load_profile("default"), seed=5)
    stats = simulator.run(rate=50, actions=60)
    assert stats.unexpected == 0
    assert stats.actions["sign_up"] > 0
    assert sum(stats.statuses[s] for s in (200, 201, 204)) > 0
    # Every invalid operation that was tried got its 4xx.
    assert sum(stats.rejected_as_expected.values()) == stats.actions["invalid_operation"]
