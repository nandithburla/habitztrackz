# HabitzTrackz Backend (FastAPI + PostgreSQL)

Minimal, privacy-respecting backend powering ONLY:
1. Optional honour-based **Social Challenges** (anonymous participant ID, display name, progress percentage only).
2. **APK Release Manifest** (`/api/v1/updates/latest`) with SHA-256 and signing certificate digest metadata.

Personal habit names, schedules, logs, journal entries, notes, and photos **never** touch this service.

## Run Locally with Docker (PostgreSQL 16 + FastAPI)
```bash
docker compose up --build
```

## Run Automated Tests
```bash
pip install -r requirements.txt
pytest -v
```
