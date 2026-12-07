import os
os.environ["DATABASE_URL"] = "sqlite:///./test_habitztrackz.db"

import pytest
from fastapi.testclient import TestClient

from app.database import Base, engine
from app.main import app


@pytest.fixture(autouse=True)
def reset_db():
    Base.metadata.drop_all(bind=engine)
    Base.metadata.create_all(bind=engine)
    yield
    Base.metadata.drop_all(bind=engine)


client = TestClient(app)


def test_health_and_updates():
    r = client.get("/health")
    assert r.status_code == 200
    assert r.json()["status"] == "ok"

    u = client.get("/api/v1/updates/latest")
    assert u.status_code == 200
    data = u.json()
    assert data["version_code"] == 1
    assert data["min_sdk"] == 28


def test_full_social_challenge_lifecycle():
    # 1. Creator creates challenge
    create_resp = client.post(
        "/api/v1/challenges",
        json={
            "title": "30-Day Consistency Sprint",
            "description": "Honour-based daily habit challenge",
            "start_date": "2026-06-01",
            "end_date": "2026-06-30",
            "creator_participant_id": "anon-creator-001",
            "creator_display_name": "Alex",
        },
    )
    assert create_resp.status_code == 201
    created = create_resp.json()
    cid = created["id"]
    invite_code = created["invite_code"]
    creator_token = created["creator_token"]

    # 2. Preview by invite code
    preview = client.get(f"/api/v1/challenges/by-code/{invite_code}")
    assert preview.status_code == 200
    assert preview.json()["title"] == "30-Day Consistency Sprint"

    # 3. Friend submits join request
    req_resp = client.post(
        f"/api/v1/challenges/{cid}/join-requests",
        json={"participant_id": "anon-friend-002", "display_name": "Sam"},
    )
    assert req_resp.status_code == 201
    req_id = req_resp.json()["request_id"]

    # 4. Creator sees pending request; non-creator does NOT
    detail_public = client.get(f"/api/v1/challenges/{cid}").json()
    assert detail_public["pending_join_requests"] == []

    detail_creator = client.get(
        f"/api/v1/challenges/{cid}", headers={"X-Creator-Token": creator_token}
    ).json()
    assert len(detail_creator["pending_join_requests"]) == 1

    # 5. Creator approves friend
    approve_resp = client.post(
        f"/api/v1/challenges/{cid}/join-requests/{req_id}/decision",
        headers={"X-Creator-Token": creator_token},
        json={"approve": True},
    )
    assert approve_resp.status_code == 200
    assert len(approve_resp.json()["participants"]) == 2

    # 6. Friend pushes numeric progress % (no personal habit name!)
    prog_resp = client.put(
        f"/api/v1/challenges/{cid}/progress",
        json={"participant_id": "anon-friend-002", "progress_percent": 78.5},
    )
    assert prog_resp.status_code == 200
    leaderboard = prog_resp.json()["participants"]
    assert leaderboard[0]["display_name"] == "Sam"
    assert leaderboard[0]["progress_percent"] == 78.5

    # 7. Creator terminates challenge early while retaining final results
    term_resp = client.post(
        f"/api/v1/challenges/{cid}/terminate",
        headers={"X-Creator-Token": creator_token},
    )
    assert term_resp.status_code == 200
    assert term_resp.json()["status"] == "TERMINATED"
    assert len(term_resp.json()["participants"]) == 2

    # Further progress updates rejected once terminated
    rejected = client.put(
        f"/api/v1/challenges/{cid}/progress",
        json={"participant_id": "anon-friend-002", "progress_percent": 90.0},
    )
    assert rejected.status_code == 400
