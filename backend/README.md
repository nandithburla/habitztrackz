# HabitzTrackz Social Challenge API

FastAPI + PostgreSQL service for **optional** social challenges. Personal habit tracking never uses it.

See `docs/PRODUCTION_ARCHITECTURE.md`, `docs/PRODUCTION_DEPLOYMENT.md` and `docs/SECURITY_AUDIT.md`.

## Local development
```powershell
cd backend
python -m venv .venv
.venv\Scripts\python -m pip install -r requirements-dev.txt
.venv\Scripts\alembic upgrade head          # SQLite by default (see .env.example)
.venv\Scripts\uvicorn app.main:app --reload
.venv\Scripts\python -m pytest -q
.venv\Scripts\ruff check .
```
To test against PostgreSQL locally: `docker compose up -d postgres` and set
`TEST_DATABASE_URL=postgresql+psycopg://habitz:local_dev_only@localhost:5432/habitztrackz`.

## Endpoints (all under `/api/v1/challenges`, credential header `X-Participant-Token`)
| Method | Path | Who |
|---|---|---|
| POST | `` | anyone (rate-limited) → returns invite code + creator token once |
| POST | `/preview` | anyone with invite code (rate-limited) |
| POST | `/join` | anyone with invite code → pending request + token once |
| GET | `/{id}` | participant (full leaderboard) / pending or rejected requester (summary and own status only) |
| POST | `/{id}/join-requests/{rid}/decision` | creator |
| DELETE | `/{id}/participants/{pid}` | creator (others) or self (leave / withdraw) |
| POST | `/{id}/progress` | participant — one per day, no backdating |
| POST | `/{id}/transfer-creator` | creator |
| POST | `/{id}/terminate` | creator |

`GET /health` (liveness), `GET /health/ready` (database + migration), `GET /api/v1/updates/latest` (307 → update manifest).
