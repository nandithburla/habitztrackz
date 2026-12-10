"""Runtime configuration. Every secret comes from environment variables; nothing sensitive has a default."""

from functools import lru_cache

from pydantic import field_validator, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


def normalize_database_url(url: str) -> str:
    """Neon/Render hand out `postgres://` or `postgresql://` URLs; SQLAlchemy needs the psycopg 3 driver name."""
    url = url.strip()
    if url.startswith("postgres://"):
        url = "postgresql://" + url[len("postgres://") :]
    if url.startswith("postgresql://"):
        url = "postgresql+psycopg://" + url[len("postgresql://") :]
    return url


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    environment: str = "development"  # "production" enables strict checks
    database_url: str = "sqlite:///./local_dev.db"

    # Comma-separated list of browser origins allowed to call the API. Empty = no CORS at all
    # (the Android app does not need CORS; the website never calls this API).
    cors_origins: str = ""

    # Where the signed update manifest lives (GitHub Releases asset). /api/v1/updates/latest redirects here.
    update_manifest_url: str = ""

    # Social challenge policy
    result_retention_days: int = 7
    max_challenge_days: int = 365
    max_participants: int = 50
    max_pending_requests: int = 100

    # Rate limiting (per client IP, per window)
    rate_limit_enabled: bool = True
    rate_limit_window_seconds: int = 60
    rate_limit_default: int = 120
    rate_limit_create: int = 5
    rate_limit_invite_lookup: int = 20
    rate_limit_join: int = 10

    # Number of reverse-proxy hops in front of the app (Render = 1) used to pick the client IP.
    trusted_proxy_hops: int = 1

    @field_validator("database_url")
    @classmethod
    def _normalize_db(cls, v: str) -> str:
        return normalize_database_url(v)

    @property
    def is_production(self) -> bool:
        return self.environment.lower() == "production"

    @property
    def cors_origin_list(self) -> list[str]:
        return [o.strip() for o in self.cors_origins.split(",") if o.strip()]

    @model_validator(mode="after")
    def _production_guards(self) -> "Settings":
        if self.is_production:
            if self.database_url.startswith("sqlite"):
                raise ValueError("DATABASE_URL must point to PostgreSQL in production.")
            if "*" in self.cors_origin_list:
                raise ValueError("Wildcard CORS is not allowed in production.")
            if any(not o.startswith("https://") for o in self.cors_origin_list):
                raise ValueError("Production CORS origins must use https://.")
            if self.update_manifest_url and not self.update_manifest_url.startswith("https://"):
                raise ValueError("UPDATE_MANIFEST_URL must use https://.")
        return self


@lru_cache
def get_settings() -> Settings:
    return Settings()


settings = get_settings()
