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
    """Every key failed (or the time budget ran out). [statuses] says how: HTTP codes, or "timeout" / "empty"."""

    def __init__(self, statuses: list[str] | None = None):
        super().__init__("unavailable")
        self.statuses = statuses or []


# Seconds a key is skipped after a failure that will not fix itself immediately.
_COOLDOWN_BY_STATUS = {401: 3600, 402: 3600, 403: 3600, 429: 60}

RETRY_WAIT_SECONDS = 2.0

_cooldown_until: dict[int, float] = {}
_lock = threading.Lock()


def reset_cooldowns() -> None:
    global _reasoning_off_rejected
    with _lock:
        _cooldown_until.clear()
    _reasoning_off_rejected = False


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


# Some models must always reason and answer HTTP 400 when asked not to. Once that happens we stop asking.
_reasoning_off_rejected = False


def _body(messages: list[dict], attempt: int, models: list[str], max_tokens: int) -> dict:
    # Each retry starts with a different model, so one slow or overloaded model does not delay every attempt.
    shift = attempt % len(models) if models else 0
    body = {
        "models": models[shift:] + models[:shift],
        "messages": messages,
        "temperature": 0.2,
        "max_tokens": max_tokens,
        "response_format": {"type": "json_object"},
    }
    if not _reasoning_off_rejected:
        # The reply is a short JSON object; "thinking" first only adds seconds.
        body["reasoning"] = {"enabled": False}
    return body


def complete(
    messages: list[dict],
    *,
    models: list[str] | None = None,
    max_tokens: int = 400,
    attempt_timeout: float | None = None,
    total_timeout: float | None = None,
    passes: int = 1,
) -> str:
    """
    Return the model's raw text answer, trying each key in order. With more [passes] the keys are tried again
    after a short wait: free models are often busy for only a few seconds.
    """
    global _reasoning_off_rejected
    models = models or settings.openrouter_model_list
    attempt_timeout = attempt_timeout or settings.assistant_attempt_timeout_seconds
    total_timeout = total_timeout or settings.assistant_total_timeout_seconds
    keys = settings.openrouter_keys
    if not keys:
        raise AssistantNotConfigured
    deadline = time.monotonic() + total_timeout
    now = time.monotonic()
    order = [i for i in range(len(keys)) if not _cooling(i, now)] or list(range(len(keys)))
    attempts = [(index, False) for index in order]
    attempt = 0
    statuses: list[str] = []

    with _client() as client:
        while attempts or passes > 1:
            if not attempts:
                passes -= 1
                if deadline - time.monotonic() < 8:
                    break
                time.sleep(RETRY_WAIT_SECONDS)
                attempts = [(index, False) for index in range(len(keys))]
                attempt += 1  # start with another model than the first time
            index, is_retry = attempts.pop(0)
            remaining = deadline - time.monotonic()
            if remaining < 3:
                break
            body = _body(messages, attempt, models, max_tokens)
            attempt += 1
            try:
                response = client.post(
                    f"{settings.openrouter_base_url.rstrip('/')}/chat/completions",
                    json=body,
                    headers={
                        "Authorization": f"Bearer {keys[index]}",
                        "HTTP-Referer": settings.assistant_referer,
                        "X-Title": "HabitzTrackz",
                    },
                    timeout=min(attempt_timeout, remaining),
                )
            except httpx.HTTPError as exc:
                log.warning("assistant: key #%d request failed (%s)", index + 1, type(exc).__name__)
                statuses.append("timeout" if isinstance(exc, httpx.TimeoutException) else "network")
                continue
            if response.status_code == 200:
                content = _content(response)
                if content:
                    return content
                log.warning("assistant: key #%d returned no usable answer", index + 1)
                statuses.append("empty")
                continue
            if response.status_code == 400 and "reasoning" in body and not is_retry:
                log.warning("assistant: model refused reasoning settings; retrying without them")
                _reasoning_off_rejected = True
                attempts.insert(0, (index, True))
                continue
            _cool_down(index, response)
            log.warning("assistant: key #%d returned HTTP %d", index + 1, response.status_code)
            statuses.append(str(response.status_code))
    raise AssistantUnavailable(statuses)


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
        try:  # a complete object followed by more text or a second object
            data, _ = json.JSONDecoder().raw_decode(text, start)
        except ValueError:
            return None
    return data if isinstance(data, dict) else None
