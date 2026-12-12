"""MongoDB claims users do exactly what spec §13 allows.

claims_app      readWrite on claims_db only (claims-service, incl. its startup indexes)
claims_extract  read on claims_db only (M1 extractor)
anonymous       nothing
"""

from __future__ import annotations

import pytest
from pymongo.errors import OperationFailure

from source_dbs import CLAIMS_DB, mongo_client

pytestmark = pytest.mark.integration

UNAUTHORIZED = 13  # MongoDB error code


def assert_unauthorized(action):
    with pytest.raises(OperationFailure) as exc_info:
        action()
    assert exc_info.value.code == UNAUTHORIZED, exc_info.value


# ---- claims_app ----


def test_app_can_read_write_and_index_claims_db(claims_app, mongo_collection):
    coll = claims_app[CLAIMS_DB][mongo_collection]
    coll.insert_one({"_id": "a", "val": "a"})
    coll.update_one({"_id": "a"}, {"$set": {"val": "b"}})
    assert coll.find_one({"_id": "a"})["val"] == "b"
    coll.create_index("val")
    coll.delete_one({"_id": "a"})


@pytest.mark.parametrize("other_db", ["admin", "edl_other_db"])
def test_app_cannot_touch_other_databases(claims_app, other_db):
    assert_unauthorized(lambda: claims_app[other_db]["x"].insert_one({"val": 1}))
    assert_unauthorized(lambda: claims_app[other_db]["x"].find_one())


def test_app_cannot_manage_users(claims_app):
    assert_unauthorized(
        lambda: claims_app[CLAIMS_DB].command(
            "createUser", "edl_intruder", pwd="x", roles=[{"role": "readWrite", "db": CLAIMS_DB}]
        )
    )


# ---- claims_extract ----


def test_extract_can_read_claims_db(claims_extract, mongo_collection):
    assert claims_extract[CLAIMS_DB][mongo_collection].find_one({"_id": "seed"})["val"] == "seed"


@pytest.mark.parametrize("write", ["insert", "update", "delete", "index", "drop"])
def test_extract_cannot_write(claims_extract, mongo_collection, write):
    coll = claims_extract[CLAIMS_DB][mongo_collection]
    action = {
        "insert": lambda: coll.insert_one({"val": "x"}),
        "update": lambda: coll.update_one({"_id": "seed"}, {"$set": {"val": "x"}}),
        "delete": lambda: coll.delete_one({"_id": "seed"}),
        "index": lambda: coll.create_index("val"),
        "drop": lambda: coll.drop(),
    }[write]
    assert_unauthorized(action)


def test_extract_cannot_read_other_databases(claims_extract):
    assert_unauthorized(lambda: claims_extract["admin"]["system.users"].find_one())


# ---- anonymous ----


def test_anonymous_cannot_read_claims_db(claims_app):  # claims_app: only to fail fast if Mongo is down
    client = mongo_client()
    try:
        assert_unauthorized(lambda: client[CLAIMS_DB].list_collection_names())
    finally:
        client.close()
