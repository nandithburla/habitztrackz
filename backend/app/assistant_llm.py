"""
OpenRouter client for the HabitzTrackz assistant.

Keys are tried in order (OPENROUTER_API_KEY_1 … _4). A key that is rejected, out of credit or rate-limited
is skipped for a while, so later requests go straight to a working key. Keys are never logged or returned:
logs name a key only by its position ("key #2").
"""

import json
import logging
import re
import threading
import time

import httpx

from app.config import settings

log = logging.getLogger("habitztrackz.assistant")


class AssistantNotConfigured(Exception):
    """No OpenRouter key is set on the server."""


class AssistantUnavailable(Exception):
    """Every key failed (or the time budget ran out)."""


# Seconds a key is skipped after a failure that will not fix itself immediately.
_COOLDOWN_BY_STATUS = {401: 3600, 402: 3600, 403: 3600, 429: 60}

_cooldown_until: dict[int, float] = {}
_lock = threading.Lock()


def reset_cooldowns() -> None:
    with _lock:
        _cooldown_until.clear()


def _cooling(index: int, now: float) -> bool:
    with _lock:
        return _cooldown_until.get(index, 0.0) > now


def _cool_down(index: int, response: httpx.Response) -> None:
    seconds = _COOLDOWN_BY_STATUS.get(response.status_code)
    if seconds is None:
        return
    retry_after = response.headers.get("retry-after", "")
    if response.status_code == 429 and retry_after.isdigit():
        seconds = min(int(retry_after), 3600)
    with _lock:
        _cooldown_until[index] = time.monotonic() + seconds


def _client() -> httpx.Client:
    """Separate function so tests can swap in a mock transport."""
    return httpx.Client(timeout=httpx.Timeout(settings.assistant_attempt_timeout_seconds, connect=5.0))


def _content(response: httpx.Response) -> str | None:
    try:
        data = response.json()
        if isinstance(data, dict) and data.get("error"):
            return None
        content = data["choices"][0]["message"]["content"]
    except (ValueError, KeyError, IndexError, TypeError):
        return None
    return content.strip() if isinstance(content, str) and content.strip() else None


def complete(messages: list[dict]) -> str:
    """Return the model's raw text answer, trying each key in order."""
    keys = settings.openrouter_keys
    if not keys:
        raise AssistantNotConfigured
    body = {
        "models": settings.openrouter_model_list,
        "messages": messages,
        "temperature": 0.2,
        "max_tokens": 600,
        "response_format": {"type": "json_object"},
    }
    deadline = time.monotonic() + settings.assistant_total_timeout_seconds
    now = time.monotonic()
    order = [i for i in range(len(keys)) if not _cooling(i, now)] or list(range(len(keys)))

    with _client() as client:
        for index in order:
            remaining = deadline - time.monotonic()
            if remaining < 3:
                break
            try:
                response = client.post(
                    f"{settings.openrouter_base_url.rstrip('/')}/chat/completions",
                    json=body,
                    headers={
                        "Authorization": f"Bearer {keys[index]}",
                        "HTTP-Referer": settings.assistant_referer,
                        "X-Title": "HabitzTrackz",
                    },
                    timeout=min(settings.assistant_attempt_timeout_seconds, remaining),
                )
            except httpx.HTTPError as exc:
                log.warning("assistant: key #%d request failed (%s)", index + 1, type(exc).__name__)
                continue
            if response.status_code == 200:
                content = _content(response)
                if content:
                    return content
                log.warning("assistant: key #%d returned no usable answer", index + 1)
                continue
            _cool_down(index, response)
            log.warning("assistant: key #%d returned HTTP %d", index + 1, response.status_code)
    raise AssistantUnavailable


_THINK = re.compile(r"<think>.*?</think>", re.DOTALL | re.IGNORECASE)


def parse_model_json(text: str) -> dict | None:
    """Pull the JSON object out of a model answer (tolerates code fences and stray text)."""
    text = _THINK.sub("", text).strip()
    start, end = text.find("{"), text.rfind("}")
    if start == -1 or end <= start:
        return None
    try:
        data = json.loads(text[start : end + 1])
    except ValueError:
        return None
    return data if isinstance(data, dict) else None
