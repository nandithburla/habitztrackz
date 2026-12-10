"""
Update-manifest pointer.

The authoritative update manifest is a static JSON asset published by the release workflow to
GitHub Releases (always online, even while this free-tier service is asleep). The Android app fetches it
directly. This endpoint only redirects to it so the API offers one stable, documented location.
"""

from fastapi import APIRouter, HTTPException
from fastapi.responses import RedirectResponse

from app.config import settings

router = APIRouter(prefix="/api/v1/updates", tags=["APK Updates"])


@router.get("/latest", include_in_schema=True)
def latest_manifest():
    if not settings.update_manifest_url:
        raise HTTPException(status_code=503, detail="Update manifest location is not configured.")
    return RedirectResponse(settings.update_manifest_url, status_code=307)
