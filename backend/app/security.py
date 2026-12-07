"""Credential generation, hashing, client-IP resolution and an in-process rate limiter."""

import hashlib
import hmac
import secrets
import threading
import time
from collections import defaultdict, deque

from fastapi import HTTPException, Request, status

from app.config import settings

# Crockford-like alphabet without ambiguous characters (no 0/O, 1/I/L).
_INVITE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"


def generate_invite_code() -> str:
    """12 random symbols from a 31-char alphabet ≈ 59 bits of entropy, formatted HTZ-XXXX-XXXX-XXXX."""
    raw = "".join(secrets.choice(_INVITE_ALPHABET) for _ in range(12))
    return f"HTZ-{raw[0:4]}-{raw[4:8]}-{raw[8:12]}"


def generate_participant_token() -> str:
    """256-bit bearer credential, returned to the client once and stored only as a hash."""
    return secrets.token_urlsafe(32)


def generate_public_id() -> str:
    """Random per-challenge participant identifier (not linkable across challenges)."""
    return secrets.token_hex(8)


def hash_secret(value: str) -> str:
    # Inputs are high-entropy random values, so a fast hash is appropriate (no password stretching needed).
    return hashlib.sha256(value.encode("utf-8")).hexdigest()


def constant_time_equals(a: str, b: str) -> bool:
    return hmac.compare_digest(a.encode("utf-8"), b.encode("utf-8"))


def client_ip(request: Request) -> str:
    hops = max(settings.trusted_proxy_hops, 0)
    forwarded = request.headers.get("x-forwarded-for", "")
    if hops and forwarded:
        parts = [p.strip() for p in forwarded.split(",") if p.strip()]
        if parts:
            return parts[-hops] if len(parts) >= hops else parts[0]
    return request.client.host if request.client else "unknown"


class SlidingWindowRateLimiter:
    """Per-key sliding window limiter. In-memory: correct for the single-instance free-tier deployment."""

    def __init__(self) -> None:
        self._hits: dict[str, deque[float]] = defaultdict(deque)
        self._lock = threading.Lock()
        self._last_sweep = time.monotonic()

    def check(self, key: str, limit: int, window_seconds: int) -> bool:
        now = time.monotonic()
        with self._lock:
            bucket = self._hits[key]
            cutoff = now - window_seconds
            while bucket and bucket[0] <= cutoff:
                bucket.popleft()
            if len(bucket) >= limit:
                return False
            bucket.append(now)
            if now - self._last_sweep > 300:
                self._sweep(now, window_seconds)
            return True

    def _sweep(self, now: float, window_seconds: int) -> None:
        cutoff = now - max(window_seconds, 3600)
        for key in [k for k, v in self._hits.items() if not v or v[-1] <= cutoff]:
            del self._hits[key]
        self._last_sweep = now

    def reset(self) -> None:
        with self._lock:
            self._hits.clear()


rate_limiter = SlidingWindowRateLimiter()


def rate_limit(bucket: str, limit_attr: str):
    """FastAPI dependency factory: limit `bucket` to settings.<limit_attr> requests per window per client IP."""

    def _dependency(request: Request) -> None:
        if not settings.rate_limit_enabled:
            return
        limit = getattr(settings, limit_attr)
        key = f"{bucket}:{client_ip(request)}"
        if not rate_limiter.check(key, limit, settings.rate_limit_window_seconds):
            raise HTTPException(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                detail="Too many requests. Please wait a minute and try again.",
                headers={"Retry-After": str(settings.rate_limit_window_seconds)},
            )

    return _dependency
