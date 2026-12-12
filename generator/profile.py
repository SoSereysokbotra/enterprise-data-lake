"""Statistical profiles (spec §4.6.3): load, validate and sample.

A profile is a YAML file in ``generator/profiles/``. Distributions are quantile tables
(``{p0: min, ..., p100: max}``) sampled by linear interpolation of the inverse CDF, so
the generated quantiles converge on the profile's values; mixes are category shares.
Validation is strict: a typo in a profile must fail loudly, not silently fall back.
"""

from __future__ import annotations

import bisect
import itertools
import math
import random
from dataclasses import dataclass, replace
from pathlib import Path
from typing import Any

import yaml

PROFILES_DIR = Path(__file__).resolve().parent / "profiles"

POLICY_TYPES = ("AUTO", "HOME", "HEALTH", "LIFE", "TRAVEL")
BILLING_FREQUENCIES = ("MONTHLY", "QUARTERLY", "ANNUAL")
PERIODS_PER_YEAR = {"MONTHLY": 12, "QUARTERLY": 4, "ANNUAL": 1}
PAYMENT_METHODS = ("CARD", "BANK_TRANSFER", "DIRECT_DEBIT")

SIMULATE_ACTIONS = (
    "sign_up",
    "sell_policy",
    "activate_policy",
    "bill_payment",
    "settle_payment",
    "refund_payment",
    "file_claim",
    "advance_claim",
    "update_customer",
    "delete_customer",
    "cancel_policy",
    "expire_policy",
    "lapse_policy",
    "invalid_operation",
)
LEGACY_DEFECTS = (
    "email_case_or_whitespace",
    "email_invalid",
    "email_missing",
    "dob_implausible",
    "policy_end_before_start",
    "policy_orphan_customer",
    "claim_approved_over_amount",
)
API_DEFECTS = ("email_case_or_whitespace", "email_invalid")


class ProfileError(ValueError):
    """The profile file is malformed; the message names the offending key."""


# ---------------------------------------------------------------- distributions


@dataclass(frozen=True)
class Quantiles:
    """A distribution given by quantile points, sampled by linear interpolation."""

    probs: tuple[float, ...]
    values: tuple[float, ...]

    @classmethod
    def parse(cls, raw: Any, where: str) -> Quantiles:
        if not isinstance(raw, dict) or not raw:
            raise ProfileError(f"{where}: expected a mapping like {{p0: .., p50: .., p100: ..}}")
        points = []
        for key, value in raw.items():
            if not (isinstance(key, str) and key.startswith("p")):
                raise ProfileError(f"{where}: key {key!r} is not of the form p<percent>")
            try:
                prob = float(key[1:]) / 100
            except ValueError:
                raise ProfileError(f"{where}: key {key!r} is not of the form p<percent>") from None
            if not 0 <= prob <= 1:
                raise ProfileError(f"{where}: {key} is outside p0..p100")
            points.append((prob, _number(value, f"{where}.{key}")))
        points.sort()
        probs = tuple(p for p, _ in points)
        values = tuple(v for _, v in points)
        if probs[0] != 0 or probs[-1] != 1:
            raise ProfileError(f"{where}: needs both p0 (minimum) and p100 (maximum)")
        if any(b < a for a, b in itertools.pairwise(values)):
            raise ProfileError(f"{where}: values must not decrease as the percentile grows")
        return cls(probs, values)

    def ppf(self, u: float) -> float:
        """Inverse CDF: the value at cumulative probability ``u`` (0..1)."""
        i = bisect.bisect_right(self.probs, u)
        if i >= len(self.probs):
            return self.values[-1]
        p0, p1 = self.probs[i - 1], self.probs[i]
        v0, v1 = self.values[i - 1], self.values[i]
        return v0 + (v1 - v0) * (u - p0) / (p1 - p0)

    def sample(self, rng: random.Random) -> float:
        return self.ppf(rng.random())

    def checked_points(self) -> list[tuple[float, float]]:
        """The interior quantiles the realism check compares (not the min and max)."""
        return [(p, v) for p, v in zip(self.probs, self.values, strict=True) if 0 < p < 1]

    def slope_at(self, prob: float) -> float:
        """Steepest inverse-CDF slope next to ``prob``: value units per unit of probability.

        Used for the standard error of a sample quantile, se = sqrt(p(1-p)/n) * slope. At a
        knot the two neighbouring segments differ; the steeper one is the conservative choice.
        """
        slopes = []
        for i in range(1, len(self.probs)):
            p0, p1 = self.probs[i - 1], self.probs[i]
            if p0 <= prob <= p1:
                slopes.append((self.values[i] - self.values[i - 1]) / (p1 - p0))
        return max(slopes)

    @property
    def maximum(self) -> float:
        return self.values[-1]


@dataclass(frozen=True)
class Mix:
    """Category shares, sampled with one uniform draw."""

    keys: tuple[Any, ...]
    shares: tuple[float, ...]
    cumulative: tuple[float, ...]

    @classmethod
    def parse(cls, raw: Any, where: str, *, allowed: tuple[Any, ...] | None = None, key_type: type = str) -> Mix:
        if not isinstance(raw, dict) or not raw:
            raise ProfileError(f"{where}: expected a mapping of category -> share")
        keys, shares = [], []
        for key, share in raw.items():
            try:
                key = key_type(key)
            except (TypeError, ValueError):
                raise ProfileError(f"{where}: key {key!r} is not a {key_type.__name__}") from None
            if allowed is not None and key not in allowed:
                raise ProfileError(f"{where}: unknown category {key!r}; allowed: {', '.join(map(str, allowed))}")
            share = _number(share, f"{where}.{key}")
            if share < 0:
                raise ProfileError(f"{where}.{key}: share must not be negative")
            keys.append(key)
            shares.append(share)
        if not math.isclose(sum(shares), 1.0, abs_tol=1e-6):
            raise ProfileError(f"{where}: shares sum to {sum(shares):.6f}, not 1")
        cumulative, total = [], 0.0
        for share in shares:
            total += share
            cumulative.append(total)
        cumulative[-1] = 1.0
        return cls(tuple(keys), tuple(shares), tuple(cumulative))

    def sample(self, rng: random.Random) -> Any:
        return self.keys[min(bisect.bisect_right(self.cumulative, rng.random()), len(self.keys) - 1)]

    def share(self, key: Any) -> float:
        return self.shares[self.keys.index(key)] if key in self.keys else 0.0

    def as_dict(self) -> dict[Any, float]:
        return dict(zip(self.keys, self.shares, strict=True))


# ---------------------------------------------------------------- profile sections


@dataclass(frozen=True)
class CustomerParams:
    age_at_as_of: Quantiles
    country_mix: Mix
    has_phone: float
    has_address: float
    update_rate_per_year: float


@dataclass(frozen=True)
class PolicyParams:
    lines_per_customer: Mix
    type_mix: Mix
    billing_frequency_mix: Mix
    term_months: int
    lead_days: Quantiles
    renewal_rate: float
    cancellation_rate_per_year: float
    annual_premium: dict[str, Quantiles]
    age_bands: tuple[int, ...]
    age_multiplier: dict[str, tuple[float, ...]]

    def multiplier(self, policy_type: str, age: float) -> float:
        band = max(bisect.bisect_right(self.age_bands, age) - 1, 0)
        return self.age_multiplier[policy_type][band]


@dataclass(frozen=True)
class BehaviourSegment:
    name: str
    share: float
    late_prob: float
    default_prob: float


@dataclass(frozen=True)
class PaymentParams:
    billing_lead_days: int
    segments: tuple[BehaviourSegment, ...]
    segment_mix: Mix
    paid_days_before_due: Quantiles
    days_late: Quantiles
    failed_attempt_given_late: float
    lapse_after_days: int
    method_mix: Mix
    refund_rate: float
    refund_after_days: Quantiles

    def segment(self, name: str) -> BehaviourSegment:
        return next(s for s in self.segments if s.name == name)

    def expected_late_share(self) -> float:
        """Share of collected instalments paid after their due date, implied by the segments."""
        paid = sum(s.share * (1 - s.default_prob) for s in self.segments)
        late = sum(s.share * s.late_prob * (1 - s.default_prob) for s in self.segments)
        return late / paid


@dataclass(frozen=True)
class ClaimParams:
    frequency_per_policy_year: dict[str, float]
    type_mix: dict[str, Mix]
    amount_by_type: dict[str, Quantiles]
    approval_rate: dict[str, float]
    filing_delay_days: Quantiles
    review_after_days: Quantiles
    processing_days: Quantiles
    approved_ratio: Quantiles
    payout_after_days: Quantiles
    documents_per_claim: Mix
    document_types: tuple[str, ...]
    adjusters: int


@dataclass(frozen=True)
class SimulateParams:
    action_weights: dict[str, float]
    defects: dict[str, float]


@dataclass(frozen=True)
class Profile:
    name: str
    version: int
    provenance: dict[str, Any]
    history_years: float
    customers: CustomerParams
    policies: PolicyParams
    payments: PaymentParams
    claims: ClaimParams
    defects: dict[str, float]
    simulate: SimulateParams
    source: Path | None = None

    def with_defects(self, rates: dict[str, float]) -> Profile:
        """A copy with other legacy defect rates, e.g. all zero for a clean dataset."""
        return replace(self, defects={name: rates.get(name, 0.0) for name in LEGACY_DEFECTS})


# ---------------------------------------------------------------- loading


def load_profile(name_or_path: str | Path) -> Profile:
    """Loads ``generator/profiles/<name>.yaml``, or a path to a YAML file."""
    path = Path(name_or_path)
    if path.suffix not in (".yaml", ".yml"):
        path = PROFILES_DIR / f"{name_or_path}.yaml"
    if not path.is_file():
        available = ", ".join(sorted(p.stem for p in PROFILES_DIR.glob("*.yaml")))
        raise ProfileError(f"profile not found: {path} (available: {available})")
    with path.open(encoding="utf-8") as handle:
        raw = yaml.safe_load(handle)
    profile = parse_profile(raw)
    return replace(profile, source=path)


def parse_profile(raw: Any) -> Profile:
    r = _Reader(raw, "profile")
    customers = r.section("customers")
    policies = r.section("policies")
    payments = r.section("payments")
    claims = r.section("claims")
    simulate = r.section("simulate")

    premium = {
        t: Quantiles.parse(q, f"policies.annual_premium.{t}")
        for t, q in policies.mapping("annual_premium", keys=POLICY_TYPES).items()
    }
    bands = tuple(int(_number(b, "policies.age_bands")) for b in policies.list("age_bands"))
    if list(bands) != sorted(bands) or not bands:
        raise ProfileError("policies.age_bands: must be increasing lower bounds")
    multipliers = {}
    for t, values in policies.mapping("age_multiplier", keys=POLICY_TYPES).items():
        if not isinstance(values, list) or len(values) != len(bands):
            raise ProfileError(f"policies.age_multiplier.{t}: needs one value per age band ({len(bands)})")
        multipliers[t] = tuple(_positive(v, f"policies.age_multiplier.{t}") for v in values)

    segments = []
    for name, seg in payments.mapping("behaviour_segments").items():
        s = _Reader(seg, f"payments.behaviour_segments.{name}")
        segments.append(BehaviourSegment(name, s.prob("share"), s.prob("late_prob"), s.prob("default_prob")))
    segment_mix = Mix.parse({s.name: s.share for s in segments}, "payments.behaviour_segments (shares)")

    claim_types = {
        t: Mix.parse(m, f"claims.type_mix.{t}") for t, m in claims.mapping("type_mix", keys=POLICY_TYPES).items()
    }
    all_claim_types = sorted({k for mix in claim_types.values() for k in mix.keys})
    amounts = {
        t: Quantiles.parse(q, f"claims.amount_by_type.{t}")
        for t, q in claims.mapping("amount_by_type", keys=tuple(all_claim_types)).items()
    }
    approval = {
        t: _prob(v, f"claims.approval_rate.{t}")
        for t, v in claims.mapping("approval_rate", keys=tuple(all_claim_types)).items()
    }

    defects = {name: _prob(v, f"defects.{name}") for name, v in r.mapping("defects", keys=LEGACY_DEFECTS).items()}
    sim_weights = {
        name: _number(v, f"simulate.action_weights.{name}")
        for name, v in simulate.mapping("action_weights", keys=SIMULATE_ACTIONS, partial=True).items()
    }
    sim_defects = {
        name: _prob(v, f"simulate.defects.{name}")
        for name, v in simulate.mapping("defects", keys=API_DEFECTS, partial=True).items()
    }

    return Profile(
        name=r.string("profile"),
        version=int(_number(r.get("version"), "version")),
        provenance=r.mapping("provenance"),
        history_years=_positive(r.section("history").get("years"), "history.years"),
        customers=CustomerParams(
            age_at_as_of=Quantiles.parse(customers.get("age_at_as_of"), "customers.age_at_as_of"),
            country_mix=Mix.parse(customers.get("country_mix"), "customers.country_mix"),
            has_phone=customers.prob("has_phone"),
            has_address=customers.prob("has_address"),
            update_rate_per_year=_number(customers.get("update_rate_per_year"), "customers.update_rate_per_year"),
        ),
        policies=PolicyParams(
            lines_per_customer=Mix.parse(
                policies.get("lines_per_customer"), "policies.lines_per_customer", key_type=int
            ),
            type_mix=Mix.parse(policies.get("type_mix"), "policies.type_mix", allowed=POLICY_TYPES),
            billing_frequency_mix=Mix.parse(
                policies.get("billing_frequency_mix"), "policies.billing_frequency_mix", allowed=BILLING_FREQUENCIES
            ),
            term_months=int(_positive(policies.get("term_months"), "policies.term_months")),
            lead_days=Quantiles.parse(policies.get("lead_days"), "policies.lead_days"),
            renewal_rate=policies.prob("renewal_rate"),
            cancellation_rate_per_year=_number(
                policies.get("cancellation_rate_per_year"), "policies.cancellation_rate_per_year"
            ),
            annual_premium=premium,
            age_bands=bands,
            age_multiplier=multipliers,
        ),
        payments=PaymentParams(
            billing_lead_days=int(_number(payments.get("billing_lead_days"), "payments.billing_lead_days")),
            segments=tuple(segments),
            segment_mix=segment_mix,
            paid_days_before_due=Quantiles.parse(payments.get("paid_days_before_due"), "payments.paid_days_before_due"),
            days_late=Quantiles.parse(payments.get("days_late"), "payments.days_late"),
            failed_attempt_given_late=payments.prob("failed_attempt_given_late"),
            lapse_after_days=int(_positive(payments.get("lapse_after_days"), "payments.lapse_after_days")),
            method_mix=Mix.parse(payments.get("method_mix"), "payments.method_mix", allowed=PAYMENT_METHODS),
            refund_rate=payments.prob("refund_rate"),
            refund_after_days=Quantiles.parse(payments.get("refund_after_days"), "payments.refund_after_days"),
        ),
        claims=ClaimParams(
            frequency_per_policy_year={
                t: _number(v, f"claims.frequency_per_policy_year.{t}")
                for t, v in claims.mapping("frequency_per_policy_year", keys=POLICY_TYPES).items()
            },
            type_mix=claim_types,
            amount_by_type=amounts,
            approval_rate=approval,
            filing_delay_days=Quantiles.parse(claims.get("filing_delay_days"), "claims.filing_delay_days"),
            review_after_days=Quantiles.parse(claims.get("review_after_days"), "claims.review_after_days"),
            processing_days=Quantiles.parse(claims.get("processing_days"), "claims.processing_days"),
            approved_ratio=Quantiles.parse(claims.get("approved_ratio"), "claims.approved_ratio"),
            payout_after_days=Quantiles.parse(claims.get("payout_after_days"), "claims.payout_after_days"),
            documents_per_claim=Mix.parse(
                claims.get("documents_per_claim"), "claims.documents_per_claim", key_type=int
            ),
            document_types=tuple(str(t) for t in claims.list("document_types")),
            adjusters=int(_positive(claims.get("adjusters"), "claims.adjusters")),
        ),
        defects=defects,
        simulate=SimulateParams(action_weights=sim_weights, defects=sim_defects),
    )


class _Reader:
    """Typed access to one mapping of the YAML, with the key path in every error."""

    def __init__(self, raw: Any, where: str):
        if not isinstance(raw, dict):
            raise ProfileError(f"{where}: expected a mapping")
        self.raw, self.where = raw, where

    def get(self, key: str) -> Any:
        if key not in self.raw:
            raise ProfileError(f"{self._path(key)}: missing")
        return self.raw[key]

    def section(self, key: str) -> _Reader:
        return _Reader(self.get(key), self._path(key))

    def mapping(self, key: str, *, keys: tuple[str, ...] | None = None, partial: bool = False) -> dict:
        value = self.get(key)
        if not isinstance(value, dict):
            raise ProfileError(f"{self._path(key)}: expected a mapping")
        if keys is not None:
            unknown = set(value) - set(keys)
            if unknown:
                raise ProfileError(f"{self._path(key)}: unknown keys {sorted(unknown)}; allowed: {', '.join(keys)}")
            missing = set(keys) - set(value)
            if missing and not partial:
                raise ProfileError(f"{self._path(key)}: missing keys {sorted(missing)}")
        return value

    def list(self, key: str) -> list:
        value = self.get(key)
        if not isinstance(value, list) or not value:
            raise ProfileError(f"{self._path(key)}: expected a non-empty list")
        return value

    def string(self, key: str) -> str:
        value = self.get(key)
        if not isinstance(value, str) or not value:
            raise ProfileError(f"{self._path(key)}: expected a non-empty string")
        return value

    def prob(self, key: str) -> float:
        return _prob(self.get(key), self._path(key))

    def _path(self, key: str) -> str:
        return key if self.where == "profile" else f"{self.where}.{key}"


def _number(value: Any, where: str) -> float:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise ProfileError(f"{where}: expected a number, got {value!r}")
    return float(value)


def _positive(value: Any, where: str) -> float:
    number = _number(value, where)
    if number <= 0:
        raise ProfileError(f"{where}: must be > 0")
    return number


def _prob(value: Any, where: str) -> float:
    number = _number(value, where)
    if not 0 <= number <= 1:
        raise ProfileError(f"{where}: must be between 0 and 1")
    return number
