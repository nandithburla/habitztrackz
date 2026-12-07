from datetime import datetime, timezone
from fastapi import APIRouter
from app.config import settings
from app.schemas import AppUpdateReleaseOut

router = APIRouter(prefix="/api/v1/updates", tags=["APK Updates"])


@router.get("/latest", response_model=AppUpdateReleaseOut)
def get_latest_release():
    return AppUpdateReleaseOut(
        version_code=settings.latest_version_code,
        version_name=settings.latest_version_name,
        release_notes=(
            "HabitzTrackz V1.0.0 — Initial Release:\n"
            "• 100% offline-first habit tracking with 5 habit types\n"
            "• Minimal, Detailed, and Customizable Template dashboards\n"
            "• Scheduled-occurrence streak engine & yearly heatmaps\n"
            "• Daily journal with compressed photos & AES-256-GCM encrypted backups\n"
            "• Biometric lock, Glance widgets, and optional privacy-first social challenges"
        ),
        apk_url=settings.latest_apk_url,
        apk_size_bytes=settings.latest_apk_size_bytes,
        sha256=settings.latest_apk_sha256,
        signing_cert_sha256=settings.latest_signing_cert_sha256,
        min_sdk=28,
        published_at=datetime.now(timezone.utc).date().isoformat(),
    )
