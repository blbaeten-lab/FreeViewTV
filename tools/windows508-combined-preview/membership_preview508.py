"""Private Windows offline membership preview. No I/O, credentials, orders, or grants."""
from dataclasses import dataclass
from datetime import datetime, timezone
from types import MappingProxyType
import re

PLANS = MappingProxyType({"MONTHLY": "month", "YEARLY": "year", "LIFETIME": "once"})
TOKEN = re.compile(r"[a-f0-9]{64}\Z")
TRIAL_SECONDS = 14 * 86400
MAX_DATE = 253402300799


def plan_text(plan):
    if plan not in PLANS:
        raise ValueError("Unknown plan")
    if plan == "LIFETIME":
        return "Lifetime is a separate one-time purchase with no trial or automatic renewal. Exact price and purchase terms must be approved."
    return ("Eligible new customers: 14 days of full-feature trial access. A payment method and explicit consent would be required at signup. "
            f"After the trial, billing repeats every {PLANS[plan]} unless canceled before the trial ends. "
            "Exact eligibility, price and dates must be confirmed by the approved purchase platform.")


@dataclass(frozen=True)
class Offer:
    plan: str
    offer_id: str
    amount_minor: int
    period: str


def offers(payload):
    """Exact validation policy of previous Windows sandbox catalog; no transport."""
    if not isinstance(payload, dict) or payload.get("mode") != "sandbox":
        raise ValueError("Sandbox catalog required")
    rows = payload.get("offers")
    if not isinstance(rows, list) or len(rows) != 3:
        raise ValueError("Incomplete sandbox catalog")
    parsed, ids = {}, set()
    for row in rows:
        if not isinstance(row, dict) or not isinstance(row.get("plan"), str):
            raise ValueError("Invalid offer")
        plan, offer_id, amount = row.get("plan"), row.get("offerId"), row.get("amountMinor")
        recurring = plan != "LIFETIME"
        if (plan not in PLANS or plan in parsed or not isinstance(offer_id, str)
                or not TOKEN.fullmatch(offer_id) or offer_id in ids or type(amount) is not int
                or not 0 < amount <= 100000000 or row.get("currency") != "USD"
                or row.get("billingPeriod") != PLANS[plan] or type(row.get("trialDays")) is not int
                or row["trialDays"] != (14 if recurring else 0) or row.get("autoRenew") is not recurring
                or row.get("trialEligibility") != ("provider_verified_new_customer_only" if recurring else "not_applicable")):
            raise ValueError("Invalid sandbox offer")
        ids.add(offer_id)
        parsed[plan] = Offer(plan, offer_id, amount, PLANS[plan])
    return tuple(parsed[plan] for plan in PLANS)


def readiness(catalog, plan, current_offer_id, accepted):
    """Validates test terms only. No purchase request or access grant is emitted."""
    try:
        quote = next((x for x in offers(catalog) if x.plan == plan), None)
        valid = quote is not None and quote.offer_id == current_offer_id and accepted is True
    except ValueError:
        valid = False
    return MappingProxyType({"testTermsValid": valid, "checkoutEnabled": False, "grantAccess": False})


def valid_time(n):
    return type(n) is int and 0 < n <= MAX_DATE


def utc(n):
    if not valid_time(n):
        return ""
    try:
        return datetime.fromtimestamp(n, timezone.utc).strftime("%Y-%m-%d %H:%M UTC")
    except (OverflowError, OSError, ValueError):
        return ""


@dataclass(frozen=True)
class Display:
    status: str
    summary: str
    trial: str = ""
    paid: str = ""
    grants_enabled: bool = False


UNKNOWN = Display("UNAVAILABLE", "No verified membership status in this preview.")
ACTIVE = frozenset(("TRIALING", "TRIAL_CANCELED", "ACTIVE", "EXPIRING", "CANCELED", "LIFETIME"))
INACTIVE = frozenset(("NONE", "INACTIVE", "TRIAL_ENDED", "TRIAL_EXPIRED", "EXPIRED", "UNAVAILABLE"))
TRIAL = frozenset(("TRIALING", "TRIAL_CANCELED", "TRIAL_ENDED", "TRIAL_EXPIRED"))
WORDS = MappingProxyType({
    "NONE": "No membership recorded.",
    "INACTIVE": "Provider reports membership inactive or revoked.",
    "TRIALING": "Provider reports an active trial with automatic renewal enabled.",
    "TRIAL_CANCELED": "Provider reports renewal canceled. Trial access remains through the reported trial end.",
    "TRIAL_ENDED": "Provider reports the trial ended early.",
    "TRIAL_EXPIRED": "Trial expired. Paid renewal has not been confirmed.",
    "ACTIVE": "Subscription active. The paid-through date is not a guarantee of renewal.",
    "EXPIRING": "Subscription is approaching expiration; check provider renewal.",
    "CANCELED": "Automatic renewal canceled. Access remains through the reported paid-through date.",
    "EXPIRED": "Subscription expired; renewal not confirmed.",
    "LIFETIME": "Lifetime membership. No subscription expiration.",
    "UNAVAILABLE": "Membership status unavailable; check again when connected.",
})


def describe(snapshot):
    """Displays externally supplied mock state. Does not derive status from clock."""
    if not isinstance(snapshot, (dict, MappingProxyType)) or type(snapshot.get("active")) is not bool:
        return UNKNOWN
    s = snapshot.get("status")
    if not isinstance(s, str) or s not in ACTIVE | INACTIVE or snapshot["active"] != (s in ACTIVE):
        return UNKNOWN
    trial, paid = "", ""
    if s in TRIAL:
        start, end = snapshot.get("trialStartedAt"), snapshot.get("trialEndsAt")
        phase, renew = snapshot.get("phase"), snapshot.get("autoRenew")
        if (snapshot.get("kind") != "SUBSCRIPTION" or type(snapshot.get("paidUntil")) is not int
                or snapshot["paidUntil"] != 0 or not valid_time(start) or not valid_time(end)
                or end - start != TRIAL_SECONDS or type(renew) is not bool or not utc(end)):
            return UNKNOWN
        if ((s == "TRIALING" and (phase != "TRIALING" or not renew))
                or (s == "TRIAL_CANCELED" and (phase != "TRIALING" or renew))
                or (s == "TRIAL_ENDED" and (phase != "TRIAL_ENDED" or renew))
                or (s == "TRIAL_EXPIRED" and phase not in ("TRIALING", "TRIAL_ENDED"))):
            return UNKNOWN
        trial = "Reported trial end: " + utc(end)
    elif s in ("ACTIVE", "EXPIRING", "CANCELED", "EXPIRED"):
        if (snapshot.get("kind") != "SUBSCRIPTION" or not valid_time(snapshot.get("paidUntil"))
                or snapshot.get("phase") not in ("PAID", None) or not utc(snapshot["paidUntil"])):
            return UNKNOWN
        if s == "CANCELED" and (snapshot.get("phase") != "PAID" or snapshot.get("autoRenew") is not False):
            return UNKNOWN
        paid = "Reported paid-through date: " + utc(snapshot["paidUntil"])
    elif s in ("NONE", "LIFETIME"):
        if snapshot.get("kind") != s or type(snapshot.get("paidUntil")) is not int or snapshot["paidUntil"] != 0:
            return UNKNOWN
    return Display(s, WORDS[s], trial, paid)


# Same deliberately fictional timestamps as the validated iPhone preview.
START = 1893456000
END = START + TRIAL_SECONDS
PAID = 1896134400


def _trial(status, active, auto_renew, phase="TRIALING"):
    return MappingProxyType(dict(kind="SUBSCRIPTION", status=status, active=active, phase=phase,
                                 paidUntil=0, trialStartedAt=START, trialEndsAt=END, autoRenew=auto_renew))


def _paid(status, active, auto_renew):
    return MappingProxyType(dict(kind="SUBSCRIPTION", status=status, active=active, phase="PAID",
                                 paidUntil=PAID, autoRenew=auto_renew))


FIXTURES = MappingProxyType({
    "No membership": MappingProxyType(dict(kind="NONE", status="NONE", active=False, paidUntil=0)),
    "Trial active": _trial("TRIALING", True, True),
    "Trial renewal canceled": _trial("TRIAL_CANCELED", True, False),
    "Trial ended early": _trial("TRIAL_ENDED", False, False, "TRIAL_ENDED"),
    "Trial expired": _trial("TRIAL_EXPIRED", False, False),
    "Paid subscription": _paid("ACTIVE", True, True),
    "Paid subscription expiring": _paid("EXPIRING", True, True),
    "Paid renewal canceled": _paid("CANCELED", True, False),
    "Paid membership expired": _paid("EXPIRED", False, False),
    "Lifetime membership": MappingProxyType(dict(kind="LIFETIME", status="LIFETIME", active=True, paidUntil=0)),
    "Inactive or revoked": MappingProxyType(dict(kind="SUBSCRIPTION", status="INACTIVE", active=False, paidUntil=0)),
    "Provider unavailable": MappingProxyType(dict(kind="NONE", status="UNAVAILABLE", active=False, paidUntil=0)),
})
