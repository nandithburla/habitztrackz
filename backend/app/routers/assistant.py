"""
AI assistant: creates habits, adds reminders and marks habits done through natural conversation.

The app sends the conversation plus the minimum context it needs (local time and the user's habit names
and ids). The server asks an OpenRouter model for a reply and at most one structured action, validates the
action, and returns it. The app performs the action on the device. Nothing here is stored or logged.
"""

import json
from typing import Annotated, Literal

from fastapi import APIRouter, Depends, HTTPException, Request, status
from pydantic import BaseModel, ConfigDict, Field, ValidationError

from app import assistant_llm
from app.config import settings
from app.security import client_ip, rate_limit, rate_limiter

router = APIRouter(prefix="/api/v1/assistant", tags=["Assistant"])


class ChatMessage(BaseModel):
    model_config = ConfigDict(extra="forbid")
    role: Literal["user", "assistant"]
    content: str = Field(min_length=1, max_length=1000)


class HabitRef(BaseModel):
    model_config = ConfigDict(extra="forbid")
    id: int
    name: str = Field(min_length=1, max_length=80)


class AssistantContext(BaseModel):
    model_config = ConfigDict(extra="forbid")
    now: str = Field(min_length=10, max_length=40, description="Device local date-time, ISO 8601")
    habits: list[HabitRef] = Field(default_factory=list, max_length=100)


class ChatRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    messages: list[ChatMessage] = Field(min_length=1, max_length=24)
    context: AssistantContext


class ReminderSpec(BaseModel):
    hour: int = Field(ge=0, le=23)
    minute: int = Field(ge=0, le=59)
    alarm: bool = False


class CreateHabitAction(BaseModel):
    type: Literal["create_habit"]
    name: str = Field(min_length=1, max_length=80)
    reminders: list[ReminderSpec] = Field(default_factory=list, max_length=5)
    habit_type: Literal["YES_NO", "NUMERICAL", "DURATION", "QUIT_AVOID", "LIMIT"] = "YES_NO"
    target: float | None = Field(default=None, gt=0, le=100000)
    unit: str | None = Field(default=None, max_length=20)
    schedule: Literal["DAILY", "WEEKDAYS"] = "DAILY"
    weekdays: list[int] = Field(default_factory=list, max_length=7)
    description: str = Field(default="", max_length=200)


class AddReminderAction(BaseModel):
    type: Literal["add_reminder"]
    habit_id: int
    reminders: list[ReminderSpec] = Field(min_length=1, max_length=5)


class CompleteHabitAction(BaseModel):
    type: Literal["complete_habit"]
    habit_id: int


Action = Annotated[CreateHabitAction | AddReminderAction | CompleteHabitAction, Field(discriminator="type")]


class ModelAnswer(BaseModel):
    reply: str = Field(min_length=1, max_length=800)
    action: Action | None = None


class ChatResponse(BaseModel):
    reply: str
    action: Action | None = None


SYSTEM_PROMPT = """You are the assistant inside HabitzTrackz, a habit-tracking Android app. You help the user, \
by voice or text, to create habits, add reminders to habits, and mark habits as done today.

Answer with ONE JSON object and nothing else: {"reply": "<text for the user>", "action": <action object or null>}

How to talk:
- reply is short plain text (one or two sentences), friendly and professional, in the user's language. No markdown.
- Ask one question at a time.

Creating a habit:
- The two essentials are the habit NAME and its REMINDER time(s). Ask for whichever is missing.
- If the user says they do not want a reminder, create the habit without one.
- Do NOT ask about anything else (type, target, schedule, colour, icon, category, priority). Use the defaults \
unless the user mentions them: a daily Yes/No habit.
- Write the name in title case and keep it short ("protein intake" -> "Protein Intake").
- If the user gives an amount, make it measurable: "drink 8 glasses of water" -> habit_type NUMERICAL, target 8, \
unit "glasses". Minutes or hours of an activity -> DURATION with target in minutes and unit "min". Quitting \
something ("stop smoking") -> QUIT_AVOID.
- If the user names weekdays ("on Monday and Thursday"), use schedule WEEKDAYS with weekdays as numbers \
(1 = Monday ... 7 = Sunday).
- Times use the user's local 24-hour clock (see context.now). "9 pm" -> hour 21, minute 0. "morning" -> 8:00, \
"afternoon" -> 14:00, "evening" -> 19:00, "night" -> 21:00. If a bare number is ambiguous ("at 7"), ask \
"7 AM or 7 PM?".
- Set "alarm": true only if the user asks for an alarm or a loud alert.
- When you have the name and the reminder answer, return the action and confirm in the reply, for example: \
"Done! Protein Intake will remind you every day at 9:00 PM. You can change its colour, icon and other settings \
in the habit." Use 12-hour times with AM/PM in replies.

Existing habits (listed in context.habits with id and name):
- To add a reminder: action add_reminder with the habit's id. If the time is missing, ask for it.
- To mark a habit done today: action complete_habit with the habit's id.
- If no habit matches, say so and offer to create it. If several match, ask which one.

Never invent an action the user did not ask for. At most one action per answer. If asked for something else, \
briefly say what you can help with.

Action formats:
{"type": "create_habit", "name": "Protein Intake", "reminders": [{"hour": 21, "minute": 0, "alarm": false}], \
"habit_type": "YES_NO", "target": null, "unit": null, "schedule": "DAILY", "weekdays": [], "description": ""}
{"type": "add_reminder", "habit_id": 12, "reminders": [{"hour": 7, "minute": 30, "alarm": true}]}
{"type": "complete_habit", "habit_id": 12}
"""

UNAVAILABLE = "The assistant is busy right now. Please try again in a minute."


def _daily_limits(request: Request) -> None:
    if not settings.rate_limit_enabled:
        return
    day = 24 * 60 * 60
    if not rate_limiter.check(f"assistant-day:{client_ip(request)}", settings.assistant_daily_limit_per_ip, day):
        raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, "Daily assistant limit reached. Try again tomorrow.")
    if not rate_limiter.check("assistant-day:all", settings.assistant_daily_limit_total, day):
        raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, "The assistant is at capacity today. Try tomorrow.")


@router.get("/status")
def assistant_status():
    """Lets the app show or hide the assistant."""
    return {"available": bool(settings.openrouter_keys)}


@router.post(
    "/chat",
    response_model=ChatResponse,
    dependencies=[Depends(rate_limit("assistant", "rate_limit_assistant"))],
)
def chat(body: ChatRequest, request: Request) -> ChatResponse:
    if not settings.openrouter_keys:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "The assistant is not set up on this server.")
    _daily_limits(request)

    context = {"now": body.context.now, "habits": [h.model_dump() for h in body.context.habits]}
    messages = [
        {"role": "system", "content": SYSTEM_PROMPT},
        {"role": "system", "content": "context = " + json.dumps(context, ensure_ascii=False)},
        *({"role": m.role, "content": m.content} for m in body.messages),
    ]
    try:
        raw = assistant_llm.complete(messages)
    except assistant_llm.AssistantUnavailable:
        raise HTTPException(status.HTTP_502_BAD_GATEWAY, UNAVAILABLE) from None

    data = assistant_llm.parse_model_json(raw)
    if data is None:
        # Plain text instead of JSON: still a useful answer, just without an action.
        return ChatResponse(reply=raw[:800])
    try:
        answer = ModelAnswer.model_validate(data)
    except ValidationError:
        reply = data.get("reply")
        if isinstance(reply, str) and reply.strip():
            return ChatResponse(reply=reply.strip()[:800])
        raise HTTPException(status.HTTP_502_BAD_GATEWAY, UNAVAILABLE) from None

    action = answer.action
    known_ids = {h.id for h in body.context.habits}
    if isinstance(action, AddReminderAction | CompleteHabitAction) and action.habit_id not in known_ids:
        return ChatResponse(reply="I couldn't find that habit. Which habit do you mean?")
    if isinstance(action, CreateHabitAction):
        action.weekdays = sorted({d for d in action.weekdays if 1 <= d <= 7})
        if action.schedule == "WEEKDAYS" and not action.weekdays:
            action.schedule = "DAILY"
        if action.habit_type in ("NUMERICAL", "DURATION", "LIMIT") and action.target is None:
            action.habit_type = "YES_NO"
    return ChatResponse(reply=answer.reply.strip(), action=action)
