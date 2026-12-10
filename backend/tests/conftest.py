"""
Test harness. Uses TEST_DATABASE_URL when set (CI runs a real PostgreSQL 16 service container);
otherwise a throwaway SQLite file. The schema is always built by running the real Alembic migrations.
"""

import os
import pathlib

_db_file = pathlib.Path(__file__).parent / "_test.db"
os.environ["DATABASE_URL"] = os.environ.get("TEST_DATABASE_URL") or f"sqlite:///{_db_file.as_posix()}"
os.environ["ENVIRONMENT"] = "test"
os.environ["UPDATE_MANIFEST_URL"] = (
    "https://github.com/example/habitztrackz/releases/latest/download/update-manifest.json"
)

import pytest  # noqa: E402
from alembic import command  # noqa: E402
from alembic.config import Config  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402

from app import maintenance  # noqa: E402
from app.config import settings  # noqa: E402
from app.database import Base, engine  # noqa: E402
from app.main import app  # noqa: E402
from app.security import rate_limiter  # noqa: E402

BACKEND_DIR = pathlib.Path(__file__).resolve().parents[1]


def _alembic_config() -> Config:
    cfg = Config(str(BACKEND_DIR / "alembic.ini"))
    cfg.set_main_option("script_location", str(BACKEND_DIR / "migrations"))
    return cfg


@pytest.fixture(scope="session", autouse=True)
def migrated_database():
    cfg = _alembic_config()
    if _has_alembic_table():
        command.downgrade(cfg, "base")
    command.upgrade(cfg, "head")
    yield
    command.downgrade(cfg, "base")
    engine.dispose()
    if _db_file.exists():
        _db_file.unlink()


def _has_alembic_table() -> bool:
    from sqlalchemy import inspect

    return inspect(engine).has_table("alembic_version")


@pytest.fixture(autouse=True)
def clean_state():
    with engine.begin() as conn:
        for table in reversed(Base.metadata.sorted_tables):
            conn.execute(table.delete())
    rate_limiter.reset()
    maintenance.reset_for_tests()
    settings.rate_limit_enabled = False
    yield
    settings.rate_limit_enabled = True


@pytest.fixture
def client():
    return TestClient(app)
