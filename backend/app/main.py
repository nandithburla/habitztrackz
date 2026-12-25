import logging
import os
import time

from fastapi import Depends, FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from sqlalchemy import text
from sqlalchemy.orm import Session
from starlette.exceptions import HTTPException as StarletteHTTPException

from app.config import settings
from app.database import get_db
from app.routers import assistant, challenges, coach, updates
from app.security import rate_limit

APP_VERSION = "1.2.0"

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
log = logging.getLogger("habitztrackz.api")

app = FastAPI(
    title="HabitzTrackz API",
    version=APP_VERSION,
    description=(
        "Privacy-minimal backend for optional HabitzTrackz features: social challenges and the AI assistant. "
        "Habit history, journals and journal photos never touch this server; nothing sent to the assistants "
        "(messages, meal photos) is stored."
    ),
    # Interactive docs are disabled in production to reduce attack surface.
    docs_url=None if settings.is_production else "/docs",
    redoc_url=None,
    openapi_url=None if settings.is_production else "/openapi.json",
)

# The API serves JSON only, so its pages may load nothing ("default-src 'none'"). The interactive docs exist
# only outside production; their page loads Swagger UI from a CDN and starts it with an inline script.
API_CSP = "default-src 'none'; frame-ancestors 'none'"
DOCS_CSP = (
    "default-src 'none'; "
    "script-src https://cdn.jsdelivr.net 'unsafe-inline'; "
    "style-src https://cdn.jsdelivr.net; "
    "img-src https://fastapi.tiangolo.com data:; "
    "connect-src 'self'; "
    "frame-ancestors 'none'"
)
DOCS_PATHS = frozenset({"/docs", "/docs/oauth2-redirect"})

if settings.cors_origin_list:
    app.add_middleware(
        CORSMiddleware,
        allow_origins=settings.cors_origin_list,
        allow_credentials=False,
        allow_methods=["GET", "POST", "DELETE"],
        allow_headers=["Content-Type", "X-Participant-Token"],
        max_age=600,
    )


@app.middleware("http")
async def security_middleware(request: Request, call_next):
    # Render terminates TLS and forwards the original scheme. Refuse plaintext in production.
    if settings.is_production and request.headers.get("x-forwarded-proto", "https") != "https":
        return JSONResponse(status_code=403, content={"detail": "HTTPS is required."})

    started = time.perf_counter()
    response = await call_next(request)
    elapsed_ms = (time.perf_counter() - started) * 1000

    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["X-Frame-Options"] = "DENY"
    response.headers["Referrer-Policy"] = "no-referrer"
    response.headers["Cache-Control"] = "no-store"
    docs_page = not settings.is_production and request.url.path in DOCS_PATHS
    response.headers["Content-Security-Policy"] = DOCS_CSP if docs_page else API_CSP
    if settings.is_production:
        response.headers["Strict-Transport-Security"] = "max-age=31536000; includeSubDomains"

    # Access log without bodies, tokens, query strings or IP addresses (no personal data in logs).
    route = request.scope.get("route")
    path_template = getattr(route, "path", "unmatched")
    log.info("%s %s -> %d (%.0f ms)", request.method, path_template, response.status_code, elapsed_ms)
    return response


@app.exception_handler(StarletteHTTPException)
async def http_exception_handler(request: Request, exc: StarletteHTTPException):
    return JSONResponse(status_code=exc.status_code, content={"detail": exc.detail}, headers=exc.headers)


@app.exception_handler(RequestValidationError)
async def validation_exception_handler(request: Request, exc: RequestValidationError):
    # Report field locations and messages only; never echo submitted values back.
    errors = [
        {"field": ".".join(str(p) for p in e.get("loc", [])[1:]), "message": e.get("msg", "")} for e in exc.errors()
    ]
    return JSONResponse(status_code=422, content={"detail": "Invalid request.", "errors": errors})


@app.exception_handler(Exception)
async def unhandled_exception_handler(request: Request, exc: Exception):
    log.exception("Unhandled error on %s %s", request.method, getattr(request.scope.get("route"), "path", "?"))
    return JSONResponse(status_code=500, content={"detail": "Internal server error."})


app.include_router(challenges.router, dependencies=[Depends(rate_limit("default", "rate_limit_default"))])
app.include_router(updates.router)
app.include_router(assistant.router)
app.include_router(coach.router)


@app.get("/health", tags=["Health"])
def health():
    """Liveness: the process is up. Used by Render's health check (does not touch the database)."""
    # RENDER_GIT_COMMIT is set by Render; reporting it lets CI confirm which commit is live (public repo).
    commit = os.environ.get("RENDER_GIT_COMMIT", "")[:12] or None
    return {"status": "ok", "service": "habitztrackz-backend", "version": APP_VERSION, "commit": commit}


@app.get("/health/ready", tags=["Health"])
def readiness(db: Session = Depends(get_db)):
    """Readiness: database reachable and migrated."""
    try:
        db.execute(text("SELECT 1"))
        revision = db.execute(text("SELECT version_num FROM alembic_version")).scalar()
    except Exception:  # noqa: BLE001
        log.warning("readiness check failed: database unavailable or not migrated")
        return JSONResponse(status_code=503, content={"status": "unavailable", "database": "error"})
    return {"status": "ok", "database": "ok", "migration": revision}
