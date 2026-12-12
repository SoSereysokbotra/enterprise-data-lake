"""Realism check (spec §4.6.7): generated data must match its profile; a mismatch must fail."""

from __future__ import annotations

import copy
from datetime import date

import pytest
import yaml

from generator.profile import PROFILES_DIR, load_profile, parse_profile
from generator.report import build_report, facts_from_bundles
from generator.world import CountingIds, WorldBuilder

AS_OF = date(2026, 12, 11)


@pytest.fixture(scope="module")
def facts():
    profile = load_profile("default")
    builder = WorldBuilder(profile, seed=3, as_of=AS_OF, ids=CountingIds())
    return facts_from_bundles(builder.bundles(5_000), AS_OF)


def test_generated_data_passes_its_profile(facts):
    report = build_report(load_profile("default"), facts)
    assert report.passed, "\n".join(c.describe() for c in report.failures)
    passed = {c.name for c in report.checks if c.status == "PASS"}
    # The well-populated checks must actually run at this size, not be skipped.
    for name in (
        "customers.age_at_as_of.p50",
        "customers.country_mix.CA",
        "policies.type_mix.AUTO",
        "policies.billing_frequency_mix.MONTHLY",
        "payments.method_mix.CARD",
        "payments.late_share (implied by behaviour_segments)",
    ):
        assert name in passed


def test_a_profile_that_does_not_match_the_data_fails(facts):
    raw = yaml.safe_load((PROFILES_DIR / "default.yaml").read_text(encoding="utf-8"))
    other = copy.deepcopy(raw)
    other["customers"]["country_mix"] = {"US": 0.40, "CA": 0.05, "GB": 0.25, "AU": 0.10, "DE": 0.10, "FR": 0.10}
    other["customers"]["age_at_as_of"]["p50"] = 47
    report = build_report(parse_profile(other), facts)
    failed = {c.name for c in report.failures}
    assert {"customers.country_mix.CA", "customers.country_mix.GB", "customers.age_at_as_of.p50"} <= failed
    assert not report.passed


def test_small_samples_are_skipped_not_passed(facts):
    report = build_report(load_profile("default"), facts)
    life_death = next(c for c in report.checks if c.name == "claims.type_mix.LIFE.DEATH")
    assert life_death.status == "SKIP" and "needs n >=" in life_death.note


def test_report_renders_counts_and_result(facts):
    report = build_report(load_profile("default"), facts)
    text = report.render()
    assert "customers 5,000" in text
    assert text.splitlines()[-1].startswith("Result: PASS")
    assert report.as_dict()["passed"] is True
