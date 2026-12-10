from datetime import UTC, datetime, timedelta

from app import maintenance
from app.database import SessionLocal
from app.models import SocialChallengeModel, SocialJoinRequestModel, SocialParticipantModel
from app.security import hash_secret
from tests.helpers import approve, auth, create_challenge, join, today


# ---------------------------------------------------------------- health & updates
def test_health_endpoints(client):
    assert client.get("/health").json()["status"] == "ok"
    ready = client.get("/health/ready")
    assert ready.status_code == 200
    assert ready.json()["migration"] == "0001_initial"


def test_update_manifest_redirect(client):
    r = client.get("/api/v1/updates/latest", follow_redirects=False)
    assert r.status_code == 307
    assert r.headers["location"].startswith("https://github.com/")


def test_security_headers_present(client):
    r = client.get("/health")
    assert r.headers["x-content-type-options"] == "nosniff"
    assert r.headers["x-frame-options"] == "DENY"
    assert r.headers["content-security-policy"] == "default-src 'none'; frame-ancestors 'none'"


def test_docs_page_may_load_swagger_ui_outside_production(client):
    r = client.get("/docs")
    assert r.status_code == 200
    csp = r.headers["content-security-policy"]
    assert "script-src https://cdn.jsdelivr.net" in csp and "frame-ancestors 'none'" in csp
    # the relaxed policy applies to the docs page only, never to API responses
    api_csp = client.get("/openapi.json").headers["content-security-policy"]
    assert api_csp == "default-src 'none'; frame-ancestors 'none'"


# ---------------------------------------------------------------- creation & credentials
def test_create_returns_credentials_and_stores_only_hashes(client):
    created = create_challenge(client)
    assert created["invite_code"].startswith("HTZ-") and len(created["invite_code"]) == 18
    assert len(created["participant_token"]) >= 40
    assert created["challenge"]["viewer"]["role"] == "CREATOR"

    with SessionLocal() as db:
        ch = db.get(SocialChallengeModel, created["challenge_id"])
        assert ch.invite_code_hash == hash_secret(created["invite_code"])
        p = db.query(SocialParticipantModel).filter_by(challenge_id=ch.id).one()
        assert p.token_hash == hash_secret(created["participant_token"])
        assert created["participant_token"] not in (p.token_hash, ch.invite_code_hash)


def test_create_validation(client):
    base = {"title": "Sprint", "description": "", "display_name": "Host"}
    t = today()
    bad = [
        {**base, "start_date": t.isoformat(), "end_date": (t - timedelta(days=1)).isoformat()},
        {**base, "start_date": (t - timedelta(days=5)).isoformat(), "end_date": t.isoformat()},
        {**base, "start_date": t.isoformat(), "end_date": (t + timedelta(days=400)).isoformat()},
        {**base, "title": " ", "start_date": t.isoformat(), "end_date": t.isoformat()},
        {**base, "display_name": "\u0000\u0007", "start_date": t.isoformat(), "end_date": t.isoformat()},
        {**base, "start_date": "not-a-date", "end_date": t.isoformat()},
    ]
    for payload in bad:
        assert client.post("/api/v1/challenges", json=payload).status_code == 422, payload


def test_validation_errors_do_not_echo_input(client):
    r = client.post("/api/v1/challenges", json={"title": "x" * 500, "display_name": "secret-value"})
    assert r.status_code == 422
    assert "secret-value" not in r.text


# ---------------------------------------------------------------- authorization
def test_detail_requires_valid_token(client):
    created = create_challenge(client)
    cid = created["challenge_id"]
    assert client.get(f"/api/v1/challenges/{cid}").status_code == 404
    assert client.get(f"/api/v1/challenges/{cid}", headers=auth("forged-token")).status_code == 404
    assert client.get("/api/v1/challenges/not-a-uuid", headers=auth("x")).status_code == 404
    ok = client.get(f"/api/v1/challenges/{cid}", headers=auth(created["participant_token"]))
    assert ok.status_code == 200
    assert "invite_code" not in ok.json()


def test_token_of_one_challenge_does_not_work_on_another(client):
    a = create_challenge(client, title="Challenge A")
    b = create_challenge(client, title="Challenge B")
    r = client.post(f"/api/v1/challenges/{b['challenge_id']}/terminate", headers=auth(a["participant_token"]))
    assert r.status_code == 403


def test_join_approval_flow(client):
    created = create_challenge(client)
    cid, ctoken = created["challenge_id"], created["participant_token"]

    preview = client.post("/api/v1/challenges/preview", json={"invite_code": created["invite_code"].lower()})
    assert preview.status_code == 200
    assert preview.json()["participant_count"] == 1

    joined = join(client, created["invite_code"])
    jtoken = joined["participant_token"]
    assert joined["challenge"]["viewer"]["role"] == "PENDING"
    # a pending requester must not see who is in the challenge or their progress
    assert joined["challenge"]["participants"] == []
    pending_view = client.get(f"/api/v1/challenges/{cid}", headers=auth(jtoken)).json()
    assert pending_view["viewer"]["role"] == "PENDING"
    assert pending_view["participants"] == []
    assert pending_view["pending_join_requests"] == []

    # pending requester cannot submit progress or approve itself
    assert (
        client.post(
            f"/api/v1/challenges/{cid}/progress",
            json={"day": today().isoformat(), "progress_percent": 10},
            headers=auth(jtoken),
        ).status_code
        == 403
    )
    assert approve(client, cid, jtoken, joined["request_id"]).status_code == 403

    detail = client.get(f"/api/v1/challenges/{cid}", headers=auth(ctoken)).json()
    assert len(detail["pending_join_requests"]) == 1

    r = approve(client, cid, ctoken, joined["request_id"])
    assert r.status_code == 200
    assert {p["display_name"] for p in r.json()["participants"]} == {"Host", "Friend"}
    assert approve(client, cid, ctoken, joined["request_id"]).status_code == 409  # already decided

    me = client.get(f"/api/v1/challenges/{cid}", headers=auth(jtoken)).json()
    assert me["viewer"]["role"] == "PARTICIPANT"
    assert me["pending_join_requests"] == []  # only the creator sees requests


def test_rejected_request(client):
    created = create_challenge(client)
    joined = join(client, created["invite_code"])
    r = approve(client, created["challenge_id"], created["participant_token"], joined["request_id"], approve_it=False)
    assert r.status_code == 200
    me = client.get(f"/api/v1/challenges/{created['challenge_id']}", headers=auth(joined["participant_token"]))
    assert me.json()["viewer"]["role"] == "REJECTED"
    assert me.json()["participants"] == []


def test_invalid_invite_codes(client):
    assert client.post("/api/v1/challenges/preview", json={"invite_code": "HTZ-1234"}).status_code == 422
    assert client.post("/api/v1/challenges/preview", json={"invite_code": "HTZ-AAAA-BBBB-CCCC"}).status_code == 404


# ---------------------------------------------------------------- progress rules
def _member(client):
    created = create_challenge(client)
    joined = join(client, created["invite_code"])
    approve(client, created["challenge_id"], created["participant_token"], joined["request_id"])
    return created, joined


def test_progress_one_per_day_and_leaderboard(client):
    created, joined = _member(client)
    cid = created["challenge_id"]
    d = today().isoformat()

    r = client.post(
        f"/api/v1/challenges/{cid}/progress",
        json={"day": d, "progress_percent": 40},
        headers=auth(joined["participant_token"]),
    )
    assert r.status_code == 201
    dup = client.post(
        f"/api/v1/challenges/{cid}/progress",
        json={"day": d, "progress_percent": 90},
        headers=auth(joined["participant_token"]),
    )
    assert dup.status_code == 409

    client.post(
        f"/api/v1/challenges/{cid}/progress",
        json={"day": d, "progress_percent": 40},
        headers=auth(created["participant_token"]),
    )
    board = client.get(f"/api/v1/challenges/{cid}", headers=auth(created["participant_token"])).json()["participants"]
    assert board[0]["display_name"] == "Friend"  # reached 40% first
    assert [p["rank"] for p in board] == [1, 1]  # equal scores share a rank
    assert board[0]["progress_percent"] == 40.0


def test_backdated_future_and_out_of_range_progress_rejected(client):
    created, joined = _member(client)
    cid, tok = created["challenge_id"], joined["participant_token"]
    for day in [today() - timedelta(days=3), today() + timedelta(days=3)]:
        r = client.post(
            f"/api/v1/challenges/{cid}/progress",
            json={"day": day.isoformat(), "progress_percent": 5},
            headers=auth(tok),
        )
        assert r.status_code == 422
    for pct in [-1, 100.5, "abc"]:
        r = client.post(
            f"/api/v1/challenges/{cid}/progress",
            json={"day": today().isoformat(), "progress_percent": pct},
            headers=auth(tok),
        )
        assert r.status_code == 422


def test_progress_cannot_go_back_to_an_earlier_day(client):
    created, joined = _member(client)
    cid, tok = created["challenge_id"], joined["participant_token"]
    tomorrow = (today() + timedelta(days=1)).isoformat()
    assert (
        client.post(
            f"/api/v1/challenges/{cid}/progress", json={"day": tomorrow, "progress_percent": 10}, headers=auth(tok)
        ).status_code
        == 201
    )
    r = client.post(
        f"/api/v1/challenges/{cid}/progress",
        json={"day": today().isoformat(), "progress_percent": 10},
        headers=auth(tok),
    )
    assert r.status_code == 422


def test_progress_before_challenge_start_rejected(client):
    created = create_challenge(client, start_offset=10)
    r = client.post(
        f"/api/v1/challenges/{created['challenge_id']}/progress",
        json={"day": today().isoformat(), "progress_percent": 10},
        headers=auth(created["participant_token"]),
    )
    assert r.status_code == 422


# ---------------------------------------------------------------- removal, leaving, transfer, termination
def test_removal_and_self_leave(client):
    created, joined = _member(client)
    cid = created["challenge_id"]
    friend_id = joined["participant_id"]
    host_id = created["participant_id"]

    # a participant cannot remove someone else, and the creator cannot leave
    assert (
        client.delete(
            f"/api/v1/challenges/{cid}/participants/{host_id}", headers=auth(joined["participant_token"])
        ).status_code
        == 403
    )
    assert (
        client.delete(
            f"/api/v1/challenges/{cid}/participants/{host_id}", headers=auth(created["participant_token"])
        ).status_code
        == 409
    )

    assert (
        client.delete(
            f"/api/v1/challenges/{cid}/participants/{friend_id}", headers=auth(created["participant_token"])
        ).status_code
        == 204
    )
    # the removed participant's token no longer works
    assert client.get(f"/api/v1/challenges/{cid}", headers=auth(joined["participant_token"])).status_code == 404

    second = join(client, created["invite_code"], name="Second")
    approve(client, cid, created["participant_token"], second["request_id"])
    assert (
        client.delete(
            f"/api/v1/challenges/{cid}/participants/{second['participant_id']}",
            headers=auth(second["participant_token"]),
        ).status_code
        == 204
    )


def test_pending_requester_can_withdraw(client):
    created = create_challenge(client)
    joined = join(client, created["invite_code"])
    r = client.delete(
        f"/api/v1/challenges/{created['challenge_id']}/participants/{joined['participant_id']}",
        headers=auth(joined["participant_token"]),
    )
    assert r.status_code == 204
    with SessionLocal() as db:
        assert db.query(SocialJoinRequestModel).count() == 0


def test_creator_transfer(client):
    created, joined = _member(client)
    cid = created["challenge_id"]
    r = client.post(
        f"/api/v1/challenges/{cid}/transfer-creator",
        json={"new_creator_participant_id": joined["participant_id"]},
        headers=auth(created["participant_token"]),
    )
    assert r.status_code == 200
    assert r.json()["viewer"]["role"] == "PARTICIPANT"
    # old creator lost privileges, new creator has them
    assert (
        client.post(f"/api/v1/challenges/{cid}/terminate", headers=auth(created["participant_token"])).status_code
        == 403
    )
    # old creator may now leave
    assert (
        client.delete(
            f"/api/v1/challenges/{cid}/participants/{created['participant_id']}",
            headers=auth(created["participant_token"]),
        ).status_code
        == 204
    )
    assert (
        client.post(f"/api/v1/challenges/{cid}/terminate", headers=auth(joined["participant_token"])).status_code == 200
    )


def test_termination_freezes_results_and_sets_retention(client):
    created, joined = _member(client)
    cid = created["challenge_id"]
    pending = join(client, created["invite_code"], name="Late")
    r = client.post(f"/api/v1/challenges/{cid}/terminate", headers=auth(created["participant_token"]))
    assert r.status_code == 200
    body = r.json()
    assert body["status"] == "TERMINATED"
    assert body["results_available_until"] is not None
    assert (
        client.post(
            f"/api/v1/challenges/{cid}/progress",
            json={"day": today().isoformat(), "progress_percent": 1},
            headers=auth(joined["participant_token"]),
        ).status_code
        == 409
    )
    assert (
        client.post(
            "/api/v1/challenges/join", json={"invite_code": created["invite_code"], "display_name": "X"}
        ).status_code
        == 409
    )
    me = client.get(f"/api/v1/challenges/{cid}", headers=auth(pending["participant_token"])).json()
    assert me["viewer"]["role"] == "REJECTED"


# ---------------------------------------------------------------- expiry & retention
def test_expiry_and_seven_day_retention(client):
    created = create_challenge(client, days=3)
    cid = created["challenge_id"]
    with SessionLocal() as db:
        ch = db.get(SocialChallengeModel, cid)
        ch.start_date = today() - timedelta(days=10)
        ch.end_date = today() - timedelta(days=5)
        db.commit()

    detail = client.get(f"/api/v1/challenges/{cid}", headers=auth(created["participant_token"])).json()
    assert detail["status"] == "COMPLETED"  # lazily expired on access

    with SessionLocal() as db:
        ch = db.get(SocialChallengeModel, cid)
        ch.purge_after = datetime.now(UTC) - timedelta(minutes=1)
        db.commit()
        result = maintenance.run_maintenance(db)
        assert result["purged"] == 1
        assert db.query(SocialParticipantModel).count() == 0  # cascade removed child rows


def test_maintenance_expires_without_access(client):
    created = create_challenge(client, days=2)
    with SessionLocal() as db:
        ch = db.get(SocialChallengeModel, created["challenge_id"])
        ch.end_date = today() - timedelta(days=3)
        db.commit()
        assert maintenance.run_maintenance(db)["expired"] == 1
        db.refresh(ch)
        assert ch.status == "COMPLETED"
        delta = ch.purge_after - ch.ended_at
        assert timedelta(days=6, hours=23) < delta <= timedelta(days=7)


# ---------------------------------------------------------------- rate limiting
def test_rate_limiting_on_invite_lookup(client):
    from app.config import settings

    settings.rate_limit_enabled = True
    limit = settings.rate_limit_invite_lookup
    codes = [
        client.post("/api/v1/challenges/preview", json={"invite_code": "HTZ-AAAA-BBBB-CCCC"}).status_code
        for _ in range(limit + 1)
    ]
    assert codes[:limit] == [404] * limit
    assert codes[-1] == 429


def test_rate_limiting_on_create(client):
    from app.config import settings

    settings.rate_limit_enabled = True
    statuses = [
        client.post(
            "/api/v1/challenges",
            json={
                "title": "Sprint",
                "display_name": "Host",
                "start_date": today().isoformat(),
                "end_date": today().isoformat(),
            },
        ).status_code
        for _ in range(settings.rate_limit_create + 1)
    ]
    assert statuses[-1] == 429
    assert statuses.count(201) == settings.rate_limit_create


# ---------------------------------------------------------------- privacy contract
def test_api_schema_has_no_private_habit_fields():
    from app.models import Base

    forbidden = {"habit_name", "habit", "journal", "note", "notes", "photo", "history", "email", "ip_address"}
    for table in Base.metadata.sorted_tables:
        for col in table.columns:
            assert col.name not in forbidden, f"{table.name}.{col.name}"
