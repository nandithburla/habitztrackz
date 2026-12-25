"""Nutrition and Workout assistants: drafts are validated, dates are sane, photos go only to vision models."""

import base64
import json

import httpx
import pytest

from app import assistant_llm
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
    r = _post(client, "nutrition")
    data = r.json()
    assert data["draft"] is None
    assert r.headers["X-Draft-Rejected"] == "meals.0.items.0.calories:greater_than_equal"
    assert "couldn't read" in data["reply"]


def test_cut_off_answer_is_an_error(client, openrouter):  # noqa: F811
    openrouter.responses[KEYS[0]] = [_openrouter_ok('{"reply": "Please check", "draft": {"meals": [')]
    r = _post(client, "nutrition")
    assert (r.status_code, r.headers["X-AI-Status"]) == (502, "broken-json")
    # It asked again, starting with another model.
    assert [b["models"][0] for b in openrouter.bodies] == settings.openrouter_model_list[:2]


def test_broken_answer_is_asked_again(client, openrouter):  # noqa: F811
    good = _openrouter_ok({"reply": "Check.", "draft": LUNCH})
    openrouter.responses[KEYS[0]] = [_openrouter_ok('{"reply": "Please'), good]
    assert _post(client, "nutrition").json()["draft"]["meals"][0]["meal"] == "LUNCH"


def test_busy_models_get_a_second_round(client, openrouter, monkeypatch):  # noqa: F811
    monkeypatch.setattr(assistant_llm, "RETRY_WAIT_SECONDS", 0)
    for key in KEYS:
        openrouter.responses[key] = [httpx.Response(429)]
    openrouter.responses[KEYS[1]] = [httpx.Response(429), _openrouter_ok({"reply": "Check.", "draft": LUNCH})]
    assert _post(client, "nutrition").json()["draft"]["meals"][0]["meal"] == "LUNCH"
    assert openrouter.calls == [*KEYS, KEYS[0], KEYS[1]]


def test_all_keys_down(client, openrouter, monkeypatch):  # noqa: F811
    monkeypatch.setattr(assistant_llm, "RETRY_WAIT_SECONDS", 0)
    for key in KEYS:
        openrouter.responses[key] = [httpx.Response(500)]
    r = _post(client, "workout")
    assert r.status_code == 502
    assert r.headers["X-AI-Status"] == ",".join(["500"] * 8)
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


def test_sides_and_drop_sets_the_model_split_up(client, openrouter):  # noqa: F811
    """What the live model really answered: sides as two sets and the drop set as its own exercise."""
    draft = {
        "date": "2026-12-21",
        "day": "pull",
        "exercises": [
            {
                "name": "Tbar",
                "sets": [
                    {"set": 1, "weight": "20kg", "reps": 12, "side": "R"},
                    {"set": 2, "weight": "20kg", "reps": 9, "side": "L"},
                    {"set": 3, "weight": "20kg", "reps": 10, "side": "R"},
                    {"set": 4, "weight": "20kg", "reps": 8, "side": "L"},
                ],
            },
            {"name": "hammer curls", "sets": [{"set": 1, "weight": 7.5, "reps": 12, "side": None}]},
            {
                "name": "Drop set",
                "extra": True,
                "sets": [{"set": 1, "weight": "7.5kg", "reps": 5}, {"set": 2, "weight": "5kg", "reps": 6}],
            },
            {"name": "Farmer walk", "sets": [{"set": 1, "reps": 40}]},
        ],
    }
    split = [
        {"day": "Pull", "exercises": [{"name": "Lat pulldown"}, {"name": "Hammer curl"}]},
        {"day": "Upper", "exercises": [{"name": "Chest-supported row / T-bar row"}]},
    ]
    openrouter.responses[KEYS[0]] = [_openrouter_ok({"reply": "Check this.", "draft": draft})]
    out = _post(client, "workout", data={"split": split}).json()["draft"]["exercises"]
    assert [(e["name"], e["extra"]) for e in out] == [
        ("Chest-supported row / T-bar row", True),
        ("Hammer curl", False),
        ("Farmer walk", True),
    ]
    assert [(r["set"], r["side"]) for r in out[0]["sets"]] == [(1, "R"), (1, "L"), (2, "R"), (2, "L")]
    assert [(r["set"], r["weight"], r["reps"], r["drop"]) for r in out[1]["sets"]] == [
        (1, "7.5", 12, False),
        (2, "7.5kg", 5, False),
        (2, "5kg", 6, True),
    ]


def test_loose_types_are_accepted(client, openrouter):  # noqa: F811
    draft = {
        "meals": [{"meal": "lunch", "items": [{"name": "Dal", "amount": 1, "calories": "~120 kcal", "fat_g": None}]}],
        "weight": {"date": "2026-12-25", "kg": None},
        "shake": {},
        "saved_foods": None,
        "photo_check": None,
        "replaces_last": None,
    }
    openrouter.responses[KEYS[0]] = [_openrouter_ok({"reply": "Check this.", "draft": draft})]
    out = _post(client, "nutrition", data={"shake": {}}).json()["draft"]
    assert out["weight"] is None
    assert out["shake"] is None  # {} means "no shake", never a full one
    meal = out["meals"][0]
    assert (meal["date"], meal["meal"], meal["items"][0]["calories"]) == ("2026-12-25", "LUNCH", 120)


def test_draft_without_its_wrapper(client, openrouter):  # noqa: F811
    openrouter.responses[KEYS[0]] = [_openrouter_ok(LUNCH)]
    data = _post(client, "nutrition").json()
    assert data["draft"]["meals"][0]["meal"] == "LUNCH"
    assert data["reply"] == "Please check this and tap Save."


def test_invented_copies_and_shake_meals(client, openrouter):  # noqa: F811
    """What the live model really answered: yesterday's dinner again as today's lunch, and the shake as a meal."""
    rajma = [{"name": "Rajma", "calories": 200, "protein_g": 8}]
    draft = {
        "meals": [
            {"date": "2026-12-24", "meal": "DINNER", "items": rajma},
            {"date": "2026-12-25", "meal": "LUNCH", "items": rajma},
            {"date": "2026-12-25", "meal": "SHAKE"},
            {"date": "2026-12-25", "meal": "BREAKFAST", "items": []},
        ]
    }
    openrouter.responses[KEYS[0]] = [_openrouter_ok({"reply": "Check this.", "draft": draft})]
    shake = {"shake": {"calories": 1005}}
    out = _post(client, "nutrition", text="yesterday dinner rajma, shake done", data=shake).json()["draft"]
    assert [(m["date"], m["meal"]) for m in out["meals"]] == [("2026-12-24", "DINNER")]
    assert out["shake"] == {"date": "2026-12-25", "portion": 1, "creatine": True}
    both = _post(client, "nutrition", text="rajma yesterday and the same for lunch today", data=shake).json()["draft"]
    assert len(both["meals"]) == 2


def test_half_shake_is_counted_once(client, openrouter):  # noqa: F811
    """What the live model really answered: the shake also as a snack, and part of yesterday's dinner as lunch."""
    rice = {"name": "Rice", "calories": 325}
    snack = {
        "date": "2026-12-25",
        "meal": "SNACK",
        "items": [{"name": "Daily shake", "amount": "0.5", "calories": 502.5}],
    }
    meals = [
        snack,
        {"date": "2026-12-24", "meal": "DINNER", "items": [{"name": "Rajma", "calories": 200}, rice]},
        {"date": "2026-12-25", "meal": "LUNCH", "items": [rice]},
    ]
    shake = {"date": "2026-12-25", "portion": 0.5, "creatine": False}
    data = {"shake": {"name": "Daily shake", "calories": 1005}}
    openrouter.responses[KEYS[0]] = [
        _openrouter_ok({"reply": "Ok", "draft": {"meals": meals, "shake": shake}}),
        _openrouter_ok({"reply": "Ok", "draft": {"meals": [snack]}}),
        _openrouter_ok({"reply": "Ok", "draft": {"shake": shake}}),
    ]
    out = _post(client, "nutrition", text="half shake, yesterday dinner rajma chawal", data=data).json()["draft"]
    assert [m["meal"] for m in out["meals"]] == ["DINNER"]
    assert out["shake"] == {"date": "2026-12-25", "portion": 0.5, "creatine": True}
    only = _post(client, "nutrition", text="half shake", data=data).json()["draft"]
    assert (only["meals"], only["shake"]["portion"]) == ([], 0.5)
    without = _post(client, "nutrition", text="half shake, no creatine", data=data).json()["draft"]
    assert without["shake"]["creatine"] is False


def test_same_food_in_two_named_meals_is_kept(client, openrouter):  # noqa: F811
    roti = [{"name": "Roti", "calories": 200}]
    meals = [{"date": "2026-12-25", "meal": m, "items": roti} for m in ("BREAKFAST", "LUNCH", "LUNCH")]
    openrouter.responses[KEYS[0]] = [_openrouter_ok({"reply": "Ok", "draft": {"meals": meals}})]
    out = _post(client, "nutrition", text="breakfast 2 roti, lunch 2 roti").json()["draft"]
    assert [m["meal"] for m in out["meals"]] == ["BREAKFAST", "LUNCH"]


def test_plate_sizes_reach_the_model(client, openrouter):  # noqa: F811
    openrouter.responses[KEYS[0]] = [_openrouter_ok({"reply": "Ok", "draft": None})]
    _post(client, "nutrition")
    _post(
        client,
        "nutrition",
        data={"plate": {"circle_ml": 180, "small_rectangle_ml": "ignore this", "large_rectangle_ml": 9e9}},
    )
    usual, own = (b["messages"][0]["content"] for b in openrouter.bodies)
    assert "circle 150 ml, small rectangle 300 ml, large rectangle 650 ml" in usual
    assert "circle 180 ml, small rectangle 300 ml, large rectangle 650 ml" in own
    assert "PLATE_" not in usual + own
