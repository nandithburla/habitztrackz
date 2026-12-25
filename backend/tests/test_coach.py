"""Nutrition and Workout assistants: drafts are validated, dates are sane, photos go only to vision models."""

import base64
import json

import httpx
import pytest

from app.config import settings
from app.routers.coach import _clean_date
from tests.test_assistant import KEYS, _openrouter_ok, openrouter  # noqa: F401  (fixture)

NOW = "2026-12-25T13:40:00"
JPEG = base64.b64encode(b"\xff\xd8\xff\xe0" + b"0" * 60).decode()

LUNCH = {
    "meals": [
        {
            "date": "2026-12-25",
            "meal": "LUNCH",
            "items": [
                {"name": "Rice", "amount": "250 g", "calories": 325, "protein_g": 6.8, "carbs_g": 71, "fat_g": 1},
                {"name": "Roti", "amount": "2", "calories": 200, "protein_g": 6, "estimated": False},
            ],
        }
    ],
    "photo_check": "The photo matches.",
}
PULL = {
    "date": "2026-12-21",
    "day": "Pull",
    "note": "I'm exhausted",
    "exercises": [
        {"name": "Lat pulldown", "sets": [{"set": 1, "weight": "7th tile", "reps": 12}]},
        {
            "name": "Hammer curl",
            "sets": [
                {"set": 1, "weight": "7.5 kg", "reps": 5},
                {"set": 1, "weight": "5 kg", "reps": 6, "drop": True},
            ],
        },
    ],
}


def _post(client, path, text="lunch: rice and 2 roti", data=None, **extra):
    body = {"messages": [{"role": "user", "content": text}], "context": {"now": NOW, "data": data or {}}, **extra}
    return client.post(f"/api/v1/assistant/{path}", json=body)


def test_not_configured(client):
    assert _post(client, "nutrition").status_code == 503
    assert _post(client, "workout").status_code == 503


def test_meal_from_text(client, openrouter):  # noqa: F811
    openrouter.responses[KEYS[0]] = [_openrouter_ok({"reply": "Please check.", "draft": LUNCH})]
    r = _post(client, "nutrition")
    assert r.status_code == 200, r.text
    draft = r.json()["draft"]
    assert [i["calories"] for i in draft["meals"][0]["items"]] == [325, 200]
    assert draft["meals"][0]["items"][0]["estimated"] is True
    # Without a photo there is nothing to compare, whatever the model claims.
    assert draft["photo_check"] == ""
    assert openrouter.bodies[0]["models"] == settings.openrouter_model_list


def test_photo_goes_to_vision_models(client, openrouter):  # noqa: F811
    openrouter.responses[KEYS[0]] = [_openrouter_ok({"reply": "Please check.", "draft": LUNCH})]
    r = _post(client, "nutrition", image_jpeg_base64=JPEG)
    assert r.status_code == 200, r.text
    assert r.json()["draft"]["photo_check"] == "The photo matches."
    sent = openrouter.bodies[0]
    assert sent["models"] == settings.openrouter_vision_model_list
    parts = sent["messages"][-1]["content"]
    assert parts[0]["type"] == "text"
    assert parts[1]["image_url"]["url"] == "data:image/jpeg;base64," + JPEG


@pytest.mark.parametrize("image", ["https://example.com/a.jpg", "iVBORw0KGgo=", ""])
def test_only_jpeg_data_is_accepted(client, openrouter, image):  # noqa: F811
    assert _post(client, "nutrition", image_jpeg_base64=image).status_code == 422
    assert openrouter.calls == []


def test_shake_only_when_the_user_has_one(client, openrouter):  # noqa: F811
    answer = {"reply": "Ok", "draft": {"shake": {"date": "2026-12-25", "portion": 0.5}}}
    openrouter.responses[KEYS[0]] = [_openrouter_ok(answer)]
    assert _post(client, "nutrition", text="half shake").json()["draft"] is None
    with_shake = _post(client, "nutrition", text="half shake", data={"shake": {"calories": 1005}}).json()
    assert with_shake["draft"]["shake"] == {"date": "2026-12-25", "portion": 0.5, "creatine": True}


def test_workout_note(client, openrouter):  # noqa: F811
    openrouter.responses[KEYS[0]] = [_openrouter_ok({"reply": "Please check.", "draft": PULL})]
    r = _post(client, "workout", text="Pull Mon December 21st ...")
    assert r.status_code == 200, r.text
    draft = r.json()["draft"]
    assert draft["date"] == "2026-12-21"
    assert draft["exercises"][0]["sets"][0]["weight"] == "7th tile"
    assert draft["exercises"][1]["sets"][1] == {"set": 1, "weight": "5 kg", "reps": 6, "side": "", "drop": True}


def test_question_has_no_draft(client, openrouter):  # noqa: F811
    openrouter.responses[KEYS[0]] = [_openrouter_ok({"reply": "You need 40 g more.", "draft": None})]
    assert _post(client, "nutrition", text="protein left?").json() == {"reply": "You need 40 g more.", "draft": None}


def test_bad_drafts_are_never_passed_on(client, openrouter):  # noqa: F811
    bad = {"meals": [{"date": "x", "meal": "LUNCH", "items": [{"name": "Rice", "calories": -5}]}]}
    openrouter.responses[KEYS[0]] = [_openrouter_ok({"reply": "Done!", "draft": bad})]
    data = _post(client, "nutrition").json()
    assert data["draft"] is None
    assert "couldn't read" in data["reply"]


def test_cut_off_answer_is_an_error(client, openrouter):  # noqa: F811
    openrouter.responses[KEYS[0]] = [_openrouter_ok('{"reply": "Please check", "draft": {"meals": [')]
    assert _post(client, "nutrition").status_code == 502


def test_all_keys_down(client, openrouter):  # noqa: F811
    for key in KEYS:
        openrouter.responses[key] = [httpx.Response(500)]
    r = _post(client, "workout")
    assert r.status_code == 502
    assert not any(key in json.dumps(r.json()) for key in KEYS)


def test_input_limits(client, openrouter):  # noqa: F811
    assert _post(client, "workout", text="x" * 6001).status_code == 422
    assert _post(client, "workout", data={"a": "x" * 17_000}).status_code == 422


def test_dates_are_never_in_the_future():
    from datetime import date

    today = date(2027, 1, 3)
    assert _clean_date("2026-12-21", today) == "2026-12-21"
    assert _clean_date("2027-12-21", today) == "2026-12-21"  # "December 21st" said in January
    assert _clean_date("nonsense", today) == "2027-01-03"
    assert _clean_date("2019-05-01", today) == "2027-01-03"
    assert _clean_date("2027-01-03T10:00", today) == "2027-01-03"
