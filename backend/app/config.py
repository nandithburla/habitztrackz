import os
from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    database_url: str = os.getenv(
        "DATABASE_URL",
        "postgresql+psycopg://habitz:habitz@localhost:5432/habitztrackz"
    )
    cors_origins: str = os.getenv("CORS_ORIGINS", "*")
    latest_version_code: int = int(os.getenv("LATEST_VERSION_CODE", "1"))
    latest_version_name: str = os.getenv("LATEST_VERSION_NAME", "1.0.0")
    latest_apk_url: str = os.getenv(
        "LATEST_APK_URL",
        "https://habitztrackz.app/downloads/HabitzTrackz-v1.0.0.apk"
    )
    latest_apk_size_bytes: int = int(os.getenv("LATEST_APK_SIZE_BYTES", "0"))
    latest_apk_sha256: str = os.getenv("LATEST_APK_SHA256", "")
    latest_signing_cert_sha256: str = os.getenv("LATEST_SIGNING_CERT_SHA256", "")


settings = Settings()
