from datetime import date, timedelta

from app.maintenance import utc_today


def today() -> date:
    return utc_today()


def create_challenge(client, *, days=30, start_offset=0, name="Host", title="30-Day Sprint"):
    start = today() + timedelta(days=start_offset)
    r = client.post(
        "/api/v1/challenges",
        json={
            "title": title,
            "description": "Honour-based challenge",
            "start_date": start.isoformat(),
            "end_date": (start + timedelta(days=days - 1)).isoformat(),
            "display_name": name,
        },
    )
    assert r.status_code == 201, r.text
    return r.json()


def join(client, invite_code, name="Friend"):
    r = client.post("/api/v1/challenges/join", json={"invite_code": invite_code, "display_name": name})
    assert r.status_code == 201, r.text
    return r.json()


def auth(token):
    return {"X-Participant-Token": token}


def approve(client, challenge_id, creator_token, request_id, approve_it=True):
    return client.post(
        f"/api/v1/challenges/{challenge_id}/join-requests/{request_id}/decision",
        json={"approve": approve_it},
        headers=auth(creator_token),
    )
