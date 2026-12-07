import pytest

from app.config import Settings, normalize_database_url


def test_database_url_normalization():
    assert (
        normalize_database_url("postgres://u:p@h/db?sslmode=require") == "postgresql+psycopg://u:p@h/db?sslmode=require"
    )
    assert normalize_database_url("postgresql://u:p@h/db").startswith("postgresql+psycopg://")
    assert normalize_database_url("sqlite:///x.db") == "sqlite:///x.db"


def test_production_rejects_insecure_configuration():
    with pytest.raises(ValueError):
        Settings(environment="production", database_url="sqlite:///x.db")
    with pytest.raises(ValueError):
        Settings(environment="production", database_url="postgresql://u:p@h/db", cors_origins="*")
    with pytest.raises(ValueError):
        Settings(environment="production", database_url="postgresql://u:p@h/db", cors_origins="http://site")
    ok = Settings(environment="production", database_url="postgresql://u:p@h/db", cors_origins="https://site.app")
    assert ok.is_production
