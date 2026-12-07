from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.config import settings
from app.database import Base, engine
from app.routers import challenges, updates

Base.metadata.create_all(bind=engine)

app = FastAPI(
    title="HabitzTrackz Social & Update API",
    version="1.0.0",
    description=(
        "Privacy-minimal backend for HabitzTrackz honour-based social challenges and signed APK release checks. "
        "Personal habit data never touches this server."
    ),
)

origins = [o.strip() for o in settings.cors_origins.split(",") if o.strip()]
app.add_middleware(
    CORSMiddleware,
    allow_origins=origins or ["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)

app.include_router(challenges.router)
app.include_router(updates.router)


@app.get("/health")
def health():
    return {"status": "ok", "service": "habitztrackz-backend", "version": "1.0.0"}
