"""Opt-in Windows sandbox membership preview. No player entitlement or persistent account data."""
from dataclasses import dataclass
from datetime import datetime, timezone
import http.client
import json
import re
import ssl
from urllib.parse import urlsplit

# These MUST remain empty in packaged builds until an operator supplies sandbox-only configuration.
SANDBOX_ACCOUNT_ORIGIN = ""
SANDBOX_CHECKOUT_ORIGIN = ""
SANDBOX_PORTAL_ORIGIN = ""
MAX_RESPONSE = 32768
TOKEN = re.compile(r"[a-f0-9]{64}\Z")
PLANS = {"MONTHLY": "month", "YEARLY": "year", "LIFETIME": "once"}
ROUTES = {"login", "logout", "checkout-offers", "checkout", "membership", "manage-billing"}
TRIAL_STATES = {"TRIALING", "TRIAL_CANCELED", "TRIAL_EXPIRED", "TRIAL_ENDED"}


def _url(value):
    if not isinstance(value, str) or not 1 <= len(value) <= 4096:
        raise ValueError("Invalid HTTPS URL")
    if any(ord(c) <= 32 or ord(c) == 127 or c == "\\" for c in value):
        raise ValueError("Invalid HTTPS URL")
    result = urlsplit(value)
    if (result.scheme != "https" or not result.hostname or result.username is not None
            or result.password is not None or "#" in value or result.port == 0
            or not re.fullmatch(r"[A-Za-z0-9.-]+", result.hostname)):
        raise ValueError("Invalid HTTPS URL")
    # Reject ambiguous authority spellings (including empty ports or IPv6); sandbox uses DNS names.
    if result.netloc.lower() != result.hostname.lower() + (f":{result.port}" if result.port is not None else ""):
        raise ValueError("Invalid URL authority")
    return result


def _identity(parsed):
    return parsed.hostname.lower(), parsed.port or 443


def origin(value):
    parsed = _url(value)
    if parsed.path not in ("", "/") or "?" in value:
        raise ValueError("Origin required")
    return _identity(parsed)


def hosted_destination(value, trusted):
    parsed = _url(value)
    if _identity(parsed) != origin(trusted):
        raise ValueError("Untrusted hosted destination")
    return value


def checkout_destination(value, trusted):
    # Stripe's actual hosted test URL includes an opaque fragment. Generic and portal links still reject fragments.
    if trusted == "https://checkout.stripe.com":
        if (not isinstance(value, str) or len(value) > 4096 or not re.fullmatch(
                r"https://checkout\.stripe\.com/c/pay/cs_test_[A-Za-z0-9]{1,160}#[A-Za-z0-9_%+=.-]{1,3000}", value)
                or re.search(r"%(?![0-9A-Fa-f]{2})", value)):
            raise ValueError("Invalid Stripe test checkout destination")
        return value
    return hosted_destination(value, trusted)


@dataclass(frozen=True)
class SandboxConfig:
    account: str
    checkout: str
    portal: str

    def __post_init__(self):
        for value in (self.account, self.checkout, self.portal):
            origin(value)


def configured():
    try:
        return SandboxConfig(SANDBOX_ACCOUNT_ORIGIN, SANDBOX_CHECKOUT_ORIGIN, SANDBOX_PORTAL_ORIGIN)
    except ValueError:
        return None


@dataclass(frozen=True)
class Offer:
    plan: str
    offer_id: str
    amount_minor: int
    period: str

    @property
    def price(self):
        return f"${self.amount_minor // 100:,}.{self.amount_minor % 100:02d} USD"

    @property
    def description(self):
        if self.plan == "LIFETIME":
            return f"{self.price} one-time payment; no trial, subscription, or automatic renewal."
        return (f"Eligible new customers: 14 days free, then {self.price} every {self.period} until canceled. "
                "Cancel before the trial ends in hosted billing to avoid the first charge. "
                "Eligibility and exact dates are confirmed at checkout.")

    def request(self, accepted):
        if accepted is not True:
            raise ValueError("Explicit consent required")
        return {"plan": self.plan, "offerId": self.offer_id, "acceptedTerms": True}


def offers(payload):
    if not isinstance(payload, dict) or payload.get("mode") != "sandbox":
        raise ValueError("Sandbox catalog required")
    rows = payload.get("offers")
    if not isinstance(rows, list) or len(rows) != 3:
        raise ValueError("Incomplete sandbox catalog")
    parsed = {}
    ids = set()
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


def _date(seconds):
    if type(seconds) is not int or not 0 < seconds <= 253402300799:
        return "Unavailable"
    return datetime.fromtimestamp(seconds, timezone.utc).strftime("%Y-%m-%d %H:%M UTC")


def membership_text(member):
    if not isinstance(member, dict) or type(member.get("active")) is not bool:
        raise ValueError("Membership unavailable")
    state, active = member.get("status"), member["active"]
    expected = {"TRIALING": True, "TRIAL_CANCELED": True, "TRIAL_EXPIRED": False, "TRIAL_ENDED": False,
                "ACTIVE": True, "EXPIRING": True, "CANCELED": True, "LIFETIME": True,
                "INACTIVE": False, "EXPIRED": False, "NONE": False}
    if not isinstance(state, str) or state not in expected or expected[state] is not active:
        raise ValueError("Membership unavailable")
    text = f"Server-reported membership: {state} ({'active' if active else 'inactive'})"
    if state in TRIAL_STATES:
        started, ends = member.get("trialStartedAt"), member.get("trialEndsAt")
        if (type(started) is not int or type(ends) is not int or started <= 0
                or ends - started != 14 * 86400 or _date(ends) == "Unavailable"
                or type(member.get("paidUntil")) is not int or member["paidUntil"] != 0):
            raise ValueError("Invalid trial window")
        if state in ("TRIALING", "TRIAL_CANCELED") and (member.get("phase") != "TRIALING"
                or member.get("autoRenew") is not (state == "TRIALING")):
            raise ValueError("Inconsistent trial status")
        explanation = {
            "TRIALING": "Provider reports automatic renewal enabled unless canceled.",
            "TRIAL_CANCELED": "Provider reports automatic renewal canceled. Trial access remains through the reported end.",
            "TRIAL_EXPIRED": "Trial expired. Paid renewal has not been confirmed.",
            "TRIAL_ENDED": "Provider reports the trial ended early.",
        }[state]
        return f"{text}\n{explanation}\nScheduled trial end: {_date(ends)}"
    if state == "CANCELED":
        text += "\nAutomatic renewal canceled; access remains through the reported paid-through date."
    if state in ("ACTIVE", "EXPIRING", "CANCELED", "EXPIRED"):
        text += f"\nPaid through: {_date(member.get('paidUntil'))}"
    return text


class HttpFailure(Exception):
    def __init__(self, status):
        super().__init__("Sandbox account request rejected")
        self.status = status


class SandboxClient:
    """Bounded HTTPS POSTs to an explicit sandbox origin; no redirects or automatic retries."""

    def __init__(self, config, connection_factory=http.client.HTTPSConnection):
        if not isinstance(config, SandboxConfig):
            raise ValueError("Sandbox configuration required")
        self.config = config
        self._connection = connection_factory

    def post(self, route, body, token=None):
        if route not in ROUTES or not isinstance(body, dict):
            raise ValueError("Invalid account request")
        if route != "login" and (not isinstance(token, str) or not TOKEN.fullmatch(token)):
            raise ValueError("Authenticated session required")
        if route == "login" and token is not None:
            raise ValueError("Unexpected token")
        data = json.dumps(body, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
        if len(data) > 4096:
            raise ValueError("Request too large")
        hostname, port = origin(self.config.account)
        headers = {"Content-Type": "application/json", "Accept": "application/json", "Cache-Control": "no-store"}
        if token is not None:
            headers["Authorization"] = "Bearer " + token
        conn = self._connection(hostname, port=port, timeout=10, context=ssl.create_default_context())
        try:
            conn.request("POST", "/v1/" + route, data, headers)
            response = conn.getresponse()
            if not 200 <= response.status < 300:
                raise HttpFailure(response.status)
            if response.getheader("Content-Type", "").split(";", 1)[0].strip().lower() != "application/json":
                raise ValueError("Unexpected response type")
            content = response.read(MAX_RESPONSE + 1)
            if not 0 < len(content) <= MAX_RESPONSE:
                raise ValueError("Invalid response size")
            def unique_pairs(pairs):
                result = {}
                for key, val in pairs:
                    if key in result:
                        raise ValueError("Duplicate JSON property")
                    result[key] = val
                return result
            result = json.loads(content.decode("utf-8"), object_pairs_hook=unique_pairs)
            if not isinstance(result, dict):
                raise ValueError("Invalid response")
            return result
        finally:
            conn.close()

    def login(self, email, password):
        if (not isinstance(email, str) or not isinstance(password, str)
                or not 1 <= len(email.encode("utf-8")) <= 254
                or not 12 <= len(password.encode("utf-8")) <= 256):
            raise ValueError("Invalid credentials")
        token = self.post("login", {"email": email, "password": password}).get("token")
        if not isinstance(token, str) or not TOKEN.fullmatch(token):
            raise ValueError("Invalid session")
        return token

    def catalog(self, token):
        return offers(self.post("checkout-offers", {}, token))

    def status(self, token):
        self.catalog(token)  # Require the server to identify itself as sandbox.
        return membership_text(self.post("membership", {}, token))

    def checkout(self, token, offer, accepted):
        if not isinstance(offer, Offer) or accepted is not True:
            raise ValueError("Explicit consent required")
        # Recheck mode and current quoted terms. Reject rather than silently accepting changed offers.
        if offer not in self.catalog(token):
            raise ValueError("Offer changed")
        return checkout_destination(self.post("checkout", offer.request(accepted), token).get("url"), self.config.checkout)

    def manage(self, token):
        self.catalog(token)
        return hosted_destination(self.post("manage-billing", {}, token).get("url"), self.config.portal)

    def logout(self, token):
        self.post("logout", {}, token)
