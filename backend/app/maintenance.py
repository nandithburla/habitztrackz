"""Challenge lifecycle maintenance: automatic expiry and 7-day result retention."""

import logging
import threading
import time
from datetime import UTC, date, datetime, timedelta

from sqlalchemy.orm import Session

from app.config import settings
from app.models import SocialChallengeModel

log = logging.getLogger("habitztrackz.maintenance")

_lock = threading.Lock()
_last_run = 0.0
_MIN_INTERVAL_SECONDS = 600


def utc_today() -> date:
    return datetime.now(UTC).date()


def is_past_end(ch: SocialChallengeModel, today: date | None = None) -> bool:
    # A challenge stays open through end_date in every timezone (UTC+14 … UTC-12), so it expires
    # once UTC "today" is more than one day past the end date.
    today = today or utc_today()
    return today > ch.end_date + timedelta(days=1)


def end_challenge(ch: SocialChallengeModel, new_status: str) -> None:
    now = datetime.now(UTC)
    ch.status = new_status
    ch.ended_at = now
    ch.purge_after = now + timedelta(days=settings.result_retention_days)


def refresh_status(db: Session, ch: SocialChallengeModel) -> None:
    if ch.status == "ACTIVE" and is_past_end(ch):
        end_challenge(ch, "COMPLETED")
        db.commit()
        db.refresh(ch)


def run_maintenance(db: Session) -> dict:
    """Expire finished challenges and purge results older than the retention window."""
    now = datetime.now(UTC)
    expired = 0
    cutoff = utc_today() - timedelta(days=1)
    for ch in db.query(SocialChallengeModel).filter(
        SocialChallengeModel.status == "ACTIVE", SocialChallengeModel.end_date < cutoff
    ):
        end_challenge(ch, "COMPLETED")
        expired += 1
    db.flush()
    purged = (
        db.query(SocialChallengeModel)
        .filter(SocialChallengeModel.purge_after.is_not(None), SocialChallengeModel.purge_after < now)
        .delete(synchronize_session=False)
    )
    db.commit()
    if expired or purged:
        log.info("maintenance expired=%d purged=%d", expired, purged)
    return {"expired": expired, "purged": purged}


def maybe_run_maintenance(db: Session) -> None:
    """Throttled maintenance, triggered by traffic (the free tier sleeps, so no long-running scheduler)."""
    global _last_run
    now = time.monotonic()
    if now - _last_run < _MIN_INTERVAL_SECONDS:
        return
    if not _lock.acquire(blocking=False):
        return
    try:
        _last_run = now
        run_maintenance(db)
    except Exception:  # noqa: BLE001 — maintenance must never break a user request
        db.rollback()
        log.exception("maintenance failed")
    finally:
        _lock.release()


def reset_for_tests() -> None:
    global _last_run
    _last_run = 0.0
