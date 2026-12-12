"""Profile loading, validation and sampling (spec §4.6.3)."""

from __future__ import annotations

import copy
import random

import pytest
import yaml

from generator.profile import (
    PROFILES_DIR,
    Mix,
    ProfileError,
    Quantiles,
    load_profile,
    parse_profile,
)


@pytest.fixture(scope="module")
def raw_default() -> dict:
    return yaml.safe_load((PROFILES_DIR / "default.yaml").read_text(encoding="utf-8"))


def test_default_profile_loads_and_documents_its_assumptions():
    profile = load_profile("default")
    assert profile.name == "default"
    assert profile.provenance["assumed"] == ["all"]
    assert profile.provenance["calibrated"] == []
    assert set(profile.claims.type_mix) == {"AUTO", "HOME", "HEALTH", "LIFE", "TRAVEL"}


def test_unknown_profile_names_the_available_ones():
    with pytest.raises(ProfileError, match="available: default"):
        load_profile("no-such-profile")


def test_quantiles_hit_their_knots_and_interpolate_between():
    q = Quantiles.parse({"p0": 0, "p50": 10, "p100": 30}, "x")
    assert q.ppf(0) == 0
    assert q.ppf(0.5) == 10
    assert q.ppf(1) == 30
    assert q.ppf(0.25) == pytest.approx(5)
    assert q.ppf(0.75) == pytest.approx(20)


def test_sampled_quantiles_converge_on_the_profile():
    q = Quantiles.parse({"p0": 100, "p10": 450, "p50": 2100, "p90": 9800, "p100": 40000}, "x")
    rng = random.Random(1)
    n = 200_000
    values = sorted(q.sample(rng) for _ in range(n))
    for prob, expected in q.checked_points():
        standard_error = (prob * (1 - prob) / n) ** 0.5 * q.slope_at(prob)
        assert abs(values[int(prob * n)] - expected) <= 4 * standard_error


def test_mix_samples_its_shares():
    mix = Mix.parse({"A": 0.7, "B": 0.2, "C": 0.1}, "x")
    rng = random.Random(2)
    draws = [mix.sample(rng) for _ in range(100_000)]
    for key, share in mix.as_dict().items():
        assert draws.count(key) / len(draws) == pytest.approx(share, abs=0.005)


@pytest.mark.parametrize(
    ("raw", "message"),
    [
        ({"p0": 1, "p50": 2}, "needs both p0"),
        ({"p0": 5, "p50": 2, "p100": 9}, "must not decrease"),
        ({"p0": 1, "median": 2, "p100": 3}, "not of the form"),
    ],
)
def test_invalid_quantiles_are_rejected(raw, message):
    with pytest.raises(ProfileError, match=message):
        Quantiles.parse(raw, "x")


def test_mix_must_sum_to_one():
    with pytest.raises(ProfileError, match=r"sum to 0\.9"):
        Mix.parse({"A": 0.5, "B": 0.4}, "x")


@pytest.mark.parametrize(
    ("path", "value", "message"),
    [
        (("policies", "type_mix"), {"AUTO": 0.5, "BOAT": 0.5}, "unknown category 'BOAT'"),
        (("defects", "email_typo"), 0.1, r"defects: unknown keys \['email_typo'\]"),
        (("payments", "refund_rate"), 1.5, "payments.refund_rate: must be between 0 and 1"),
        (("claims", "approval_rate"), {"COLLISION": 0.9}, "claims.approval_rate: missing keys"),
    ],
)
def test_profile_errors_name_the_offending_key(raw_default, path, value, message):
    raw = copy.deepcopy(raw_default)
    raw[path[0]][path[1]] = value
    with pytest.raises(ProfileError, match=message):
        parse_profile(raw)


def test_premium_multiplier_uses_the_age_band():
    p = load_profile("default").policies
    assert p.multiplier("AUTO", 18) == 1.60
    assert p.multiplier("AUTO", 24.9) == 1.60
    assert p.multiplier("AUTO", 25) == 1.15
    assert p.multiplier("LIFE", 80) == 3.50


def test_expected_late_share_follows_the_segments():
    payments = load_profile("default").payments
    paid = sum(s.share * (1 - s.default_prob) for s in payments.segments)
    late = sum(s.share * s.late_prob * (1 - s.default_prob) for s in payments.segments)
    assert payments.expected_late_share() == pytest.approx(late / paid)
