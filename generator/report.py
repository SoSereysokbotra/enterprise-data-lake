"""Realism check: does the data match its profile? (spec §4.6.7)

Compares what is observable in the source systems with the profile:

* quantiles (p10, p50, ...) fail if they deviate by more than 5 % (relative);
* category shares and rates fail if they deviate by more than 2 percentage points.

A check whose sampling error is too large to judge (three standard errors exceed the
tolerance) is reported as ``SKIP`` with the sample size it would need, never as a pass
or a failure. Profile parameters the source systems cannot reveal (e.g. product lines per
customer, the individual payment-behaviour segments) are listed as not checked.

The input is a :class:`Facts` object, built either from an in-memory dataset
(:func:`facts_from_bundles`) or from the databases (``generator.sources``).
"""

from __future__ import annotations

import math
from collections import Counter, defaultdict
from collections.abc import Iterable
from dataclasses import dataclass, field
from datetime import UTC, date, datetime, time, timedelta

from generator.profile import PERIODS_PER_YEAR, Mix, Profile, Quantiles
from generator.world import DAYS_PER_YEAR, Bundle

QUANTILE_TOLERANCE = 0.05  # relative
SHARE_TOLERANCE = 0.02  # absolute (2 percentage points)
SIGMAS = 3  # a check runs only if 3 standard errors fit in its tolerance

NOT_OBSERVABLE = (
    "policies.lines_per_customer (renewals are separate rows; lines are not linked at the source)",
    "payments.behaviour_segments individually (checked through the implied late-payment share)",
    "policies.lead_days, payments.paid_days_before_due, claims.filing_delay_days, review_after_days, "
    "payout_after_days (durations between events not all stored)",
    "customers.update_rate_per_year, policies.renewal_rate, cancellation_rate_per_year",
)


# ---------------------------------------------------------------- input


@dataclass(slots=True)
class PolicyFact:
    policy_id: int
    customer_id: int
    policy_type: str
    billing_frequency: str
    premium_amount: float
    start_date: date
    end_date: date
    status: str
    updated_at: datetime


@dataclass(slots=True)
class ClaimFact:
    policy_id: int
    claim_type: str
    claim_amount: float
    status: str
    filed_at: datetime
    closed_at: datetime | None  # first APPROVED / REJECTED / PAID, §3 Q4


@dataclass
class Facts:
    as_of: date
    customers: dict[int, tuple[date | None, str | None]] = field(default_factory=dict)  # id -> (dob, country)
    policies: list[PolicyFact] = field(default_factory=list)
    claims: list[ClaimFact] = field(default_factory=list)
    # Collected instalments: (due_date, payment_date.date(), method)
    collected: list[tuple[date, date, str | None]] = field(default_factory=list)
    counts: Counter = field(default_factory=Counter)


CLOSED = ("APPROVED", "REJECTED", "PAID")


def facts_from_bundles(bundles: Iterable[Bundle], as_of: date) -> Facts:
    facts = Facts(as_of)
    for b in bundles:
        c = b.customer
        facts.customers[c.customer_id] = (c.date_of_birth, c.country_code)
        facts.counts["customers"] += 1
        for p in b.policies:
            facts.policies.append(
                PolicyFact(
                    p.policy_id,
                    p.customer_id,
                    p.policy_type,
                    p.billing_frequency,
                    float(p.premium_amount),
                    p.start_date,
                    p.end_date,
                    p.status,
                    p.updated_at,
                )
            )
        facts.counts["policies"] += len(b.policies)
        for pay in b.payments:
            if pay.payment_date is not None:
                facts.collected.append((pay.due_date, pay.payment_date.date(), pay.method))
        facts.counts["payments"] += len(b.payments)
        for cl in b.claims:
            closed = next((at for s, at in cl.status_history if s in CLOSED), None)
            facts.claims.append(
                ClaimFact(cl.policy_id, cl.claim_type, float(cl.claim_amount), cl.status, cl.filed_at, closed)
            )
        facts.counts["claims"] += len(b.claims)
    return facts


# ---------------------------------------------------------------- results


@dataclass(frozen=True)
class Check:
    name: str
    expected: float
    actual: float | None
    n: int
    tolerance: float
    kind: str  # "quantile" (relative tolerance) or "share" (absolute)
    status: str  # PASS, FAIL or SKIP
    note: str = ""

    def describe(self) -> str:
        if self.actual is None:
            return f"{self.status:4}  {self.name}: no data"
        if self.kind == "quantile":
            dev = (self.actual - self.expected) / self.expected if self.expected else 0.0
            body = f"expected {self.expected:,.2f}, got {self.actual:,.2f} ({dev:+.1%}, n={self.n:,})"
        else:
            points = (self.actual - self.expected) * 100
            body = f"expected {self.expected:.3f}, got {self.actual:.3f} ({points:+.2f} pp, n={self.n:,})"
        return f"{self.status:4}  {self.name}: {body}{'  ' + self.note if self.note else ''}"


@dataclass
class Report:
    profile: str
    as_of: date
    counts: dict[str, int]
    checks: list[Check]

    @property
    def failures(self) -> list[Check]:
        return [c for c in self.checks if c.status == "FAIL"]

    @property
    def passed(self) -> bool:
        return not self.failures

    def summary(self) -> dict[str, int]:
        return dict(Counter(c.status for c in self.checks))

    def render(self) -> str:
        lines = [
            f"Realism report: profile {self.profile}, as of {self.as_of}",
            "Rows: " + ", ".join(f"{k} {v:,}" for k, v in sorted(self.counts.items())),
            "",
        ]
        lines += [c.describe() for c in sorted(self.checks, key=lambda c: ("FAIL", "PASS", "SKIP").index(c.status))]
        lines += ["", "Not checked (not observable at the source):"] + [f"  - {item}" for item in NOT_OBSERVABLE]
        s = self.summary()
        lines += [
            "",
            f"Result: {'PASS' if self.passed else 'FAIL'} "
            f"({s.get('PASS', 0)} passed, {s.get('FAIL', 0)} failed, {s.get('SKIP', 0)} skipped)",
        ]
        return "\n".join(lines)

    def as_dict(self) -> dict:
        return {
            "profile": self.profile,
            "as_of": self.as_of.isoformat(),
            "counts": self.counts,
            "passed": self.passed,
            "summary": self.summary(),
            "checks": [c.__dict__ for c in self.checks],
        }


# ---------------------------------------------------------------- checks


def build_report(profile: Profile, facts: Facts) -> Report:
    checks: list[Check] = []
    as_of = facts.as_of

    # Customers: age at the as-of date, country mix.
    ages = [(as_of - dob).days / DAYS_PER_YEAR for dob, _ in facts.customers.values() if dob]
    checks += _quantiles("customers.age_at_as_of", profile.customers.age_at_as_of, ages)
    checks += _shares(
        "customers.country_mix",
        profile.customers.country_mix,
        [country for _, country in facts.customers.values() if country],
    )

    # Policies: type and billing mix; annual premium normalised to the reference age band.
    valid = [p for p in facts.policies if p.end_date >= p.start_date]
    checks += _shares("policies.type_mix", profile.policies.type_mix, [p.policy_type for p in valid])
    checks += _shares(
        "policies.billing_frequency_mix", profile.policies.billing_frequency_mix, [p.billing_frequency for p in valid]
    )
    base: dict[str, list[float]] = defaultdict(list)
    for p in valid:
        dob = facts.customers.get(p.customer_id, (None, None))[0]
        if dob is None:
            continue  # orphan reference or no birth date
        age = (p.start_date - dob).days / DAYS_PER_YEAR
        if not 18 <= age <= 110:
            continue  # implausible birth date (a defect)
        annual = p.premium_amount * PERIODS_PER_YEAR[p.billing_frequency]
        base[p.policy_type].append(annual / profile.policies.multiplier(p.policy_type, age))
    for policy_type, quantiles in profile.policies.annual_premium.items():
        checks += _quantiles(f"policies.annual_premium.{policy_type}", quantiles, base[policy_type])

    # Claims: frequency per policy-year, type mix per policy type, amounts, approval, processing time.
    by_policy = {p.policy_id: p for p in valid}
    exposure: dict[str, float] = defaultdict(float)
    for p in valid:
        if p.status == "PENDING":
            continue
        last = min(p.end_date, as_of - timedelta(days=1))
        if p.status in ("CANCELLED", "LAPSED"):
            last = min(last, p.updated_at.date() - timedelta(days=1))
        exposure[p.policy_type] += max((last - p.start_date).days + 1, 0) / DAYS_PER_YEAR
    claim_counts: Counter = Counter()
    types_by_policy_type: dict[str, list[str]] = defaultdict(list)
    for c in facts.claims:
        policy = by_policy.get(c.policy_id)
        if policy is None:
            continue
        claim_counts[policy.policy_type] += 1
        types_by_policy_type[policy.policy_type].append(c.claim_type)
    for policy_type, rate in profile.claims.frequency_per_policy_year.items():
        checks.append(
            _rate(
                f"claims.frequency_per_policy_year.{policy_type}",
                rate,
                claim_counts[policy_type],
                exposure[policy_type],
            )
        )
    for policy_type, mix in profile.claims.type_mix.items():
        checks += _shares(f"claims.type_mix.{policy_type}", mix, types_by_policy_type[policy_type])

    amounts: dict[str, list[float]] = defaultdict(list)
    decisions: dict[str, list[bool]] = defaultdict(list)
    processing: list[float] = []
    # Only claims old enough that even the slowest one has been decided: no censoring bias.
    settled_before = datetime.combine(as_of, time(0), UTC) - timedelta(days=profile.claims.processing_days.maximum)
    for c in facts.claims:
        amounts[c.claim_type].append(c.claim_amount)
        if c.status in CLOSED:
            decisions[c.claim_type].append(c.status != "REJECTED")
        if c.closed_at is not None and c.filed_at < settled_before:
            processing.append((c.closed_at - c.filed_at).total_seconds() / 86400)
    for claim_type, quantiles in profile.claims.amount_by_type.items():
        checks += _quantiles(f"claims.amount_by_type.{claim_type}", quantiles, amounts[claim_type])
    for claim_type, rate in profile.claims.approval_rate.items():
        outcomes = decisions[claim_type]
        checks.append(_share(f"claims.approval_rate.{claim_type}", rate, sum(outcomes), len(outcomes)))
    checks += _quantiles(
        "claims.processing_days",
        profile.claims.processing_days,
        processing,
        note="claims filed before as-of minus the longest processing time",
    )

    # Payments: method mix; late share among instalments whose outcome is known by now.
    settled_due = as_of - timedelta(days=profile.payments.days_late.maximum + 1)
    methods = [m for _, _, m in facts.collected if m]
    checks += _shares("payments.method_mix", profile.payments.method_mix, methods)
    late = [paid > due for due, paid, _ in facts.collected if due < settled_due]
    checks.append(
        _share(
            "payments.late_share (implied by behaviour_segments)",
            profile.payments.expected_late_share(),
            sum(late),
            len(late),
        )
    )

    return Report(profile.name, as_of, dict(facts.counts), checks)


def _quantiles(name: str, profile_q: Quantiles, values: list[float], note: str = "") -> list[Check]:
    if not values:
        return [Check(f"{name} (all)", 0, None, 0, QUANTILE_TOLERANCE, "quantile", "SKIP", "no data")]
    ordered = sorted(values)
    n = len(ordered)
    checks = []
    for prob, expected in profile_q.checked_points():
        actual = _sample_quantile(ordered, prob)
        tolerance = QUANTILE_TOLERANCE * abs(expected)
        unit_se = math.sqrt(prob * (1 - prob)) * profile_q.slope_at(prob)
        label = f"{name}.p{prob * 100:g}"
        if SIGMAS * unit_se / math.sqrt(n) > tolerance:
            needed = math.ceil((SIGMAS * unit_se / tolerance) ** 2)
            checks.append(
                Check(
                    label,
                    expected,
                    actual,
                    n,
                    QUANTILE_TOLERANCE,
                    "quantile",
                    "SKIP",
                    f"sample too small (needs n >= {needed:,})",
                )
            )
            continue
        ok = abs(actual - expected) <= tolerance
        checks.append(Check(label, expected, actual, n, QUANTILE_TOLERANCE, "quantile", "PASS" if ok else "FAIL", note))
    return checks


def _shares(name: str, mix: Mix, observed: list) -> list[Check]:
    counts = Counter(observed)
    n = len(observed)
    checks = [_share(f"{name}.{key}", mix.share(key), counts.get(key, 0), n) for key in mix.keys]
    unexpected = sorted(set(counts) - set(mix.keys), key=str)
    for key in unexpected:
        checks.append(_share(f"{name}.{key} (not in profile)", 0.0, counts[key], n))
    return checks


def _share(name: str, expected: float, hits: int, n: int) -> Check:
    if n == 0:
        return Check(name, expected, None, 0, SHARE_TOLERANCE, "share", "SKIP", "no data")
    actual = hits / n
    se = math.sqrt(max(expected * (1 - expected), 1e-12) / n)
    if SIGMAS * se > SHARE_TOLERANCE:
        needed = math.ceil(expected * (1 - expected) * (SIGMAS / SHARE_TOLERANCE) ** 2)
        return Check(
            name, expected, actual, n, SHARE_TOLERANCE, "share", "SKIP", f"sample too small (needs n >= {needed:,})"
        )
    ok = abs(actual - expected) <= SHARE_TOLERANCE
    return Check(name, expected, actual, n, SHARE_TOLERANCE, "share", "PASS" if ok else "FAIL")


def _rate(name: str, expected: float, events: int, exposure_years: float) -> Check:
    """A Poisson rate per policy-year; the standard error is sqrt(rate / exposure)."""
    if exposure_years <= 0:
        return Check(name, expected, None, 0, SHARE_TOLERANCE, "share", "SKIP", "no exposure")
    actual = events / exposure_years
    se = math.sqrt(max(expected, 1e-12) / exposure_years)
    n = round(exposure_years)
    if SIGMAS * se > SHARE_TOLERANCE:
        needed = math.ceil(expected * (SIGMAS / SHARE_TOLERANCE) ** 2)
        return Check(
            name,
            expected,
            actual,
            n,
            SHARE_TOLERANCE,
            "share",
            "SKIP",
            f"exposure too small (needs >= {needed:,} policy-years)",
        )
    ok = abs(actual - expected) <= SHARE_TOLERANCE
    return Check(name, expected, actual, n, SHARE_TOLERANCE, "share", "PASS" if ok else "FAIL", "per policy-year")


def _sample_quantile(ordered: list[float], prob: float) -> float:
    """Linear-interpolation sample quantile (numpy's default, 'type 7')."""
    position = prob * (len(ordered) - 1)
    lower = math.floor(position)
    upper = min(lower + 1, len(ordered) - 1)
    return ordered[lower] + (ordered[upper] - ordered[lower]) * (position - lower)
