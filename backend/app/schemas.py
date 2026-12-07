import re
import unicodedata
from datetime import date

from pydantic import BaseModel, Field, field_validator

_WS = re.compile(r"\s+")
INVITE_CODE_PATTERN = re.compile(r"^HTZ-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$")


def clean_text(value: str) -> str:
    """Remove control/format characters and collapse whitespace."""
    value = "".join(ch for ch in value if unicodedata.category(ch)[0] != "C" or ch in "\n")
    return value.strip()


def clean_single_line(value: str) -> str:
    return _WS.sub(" ", clean_text(value)).strip()


def normalize_invite_code(value: str) -> str:
    code = re.sub(r"[\s]", "", value or "").upper()
    if not code.startswith("HTZ-") and len(code) == 12:
        code = f"HTZ-{code[0:4]}-{code[4:8]}-{code[8:12]}"
    return code


class _DisplayNameMixin(BaseModel):
    display_name: str = Field(..., min_length=1, max_length=40)

    @field_validator("display_name")
    @classmethod
    def _clean_name(cls, v: str) -> str:
        v = clean_single_line(v)
        if not v:
            raise ValueError("Display name cannot be empty.")
        return v[:40]


class CreateChallengeRequest(_DisplayNameMixin):
    title: str = Field(..., min_length=2, max_length=80)
    description: str = Field(default="", max_length=500)
    start_date: date
    end_date: date

    @field_validator("title")
    @classmethod
    def _clean_title(cls, v: str) -> str:
        v = clean_single_line(v)
        if len(v) < 2:
            raise ValueError("Title must be at least 2 characters.")
        return v

    @field_validator("description")
    @classmethod
    def _clean_desc(cls, v: str) -> str:
        return clean_text(v)[:500]


class InviteCodeRequest(BaseModel):
    invite_code: str = Field(..., min_length=12, max_length=24)

    @field_validator("invite_code")
    @classmethod
    def _norm(cls, v: str) -> str:
        code = normalize_invite_code(v)
        if not INVITE_CODE_PATTERN.match(code):
            raise ValueError("Invite code format is invalid.")
        return code


class JoinChallengeRequest(InviteCodeRequest, _DisplayNameMixin):
    pass


class JoinRequestDecision(BaseModel):
    approve: bool


class SubmitProgressRequest(BaseModel):
    day: date
    progress_percent: float = Field(..., ge=0.0, le=100.0)


class TransferCreatorRequest(BaseModel):
    new_creator_participant_id: str = Field(..., min_length=8, max_length=32)


class ParticipantOut(BaseModel):
    participant_id: str
    display_name: str
    progress_percent: float
    rank: int
    is_creator: bool
    last_progress_day: date | None = None


class JoinRequestOut(BaseModel):
    request_id: str
    participant_id: str
    display_name: str
    requested_at: str


class ViewerOut(BaseModel):
    participant_id: str
    role: str  # CREATOR | PARTICIPANT | PENDING | REJECTED
    last_progress_day: date | None = None


class ChallengeDetailResponse(BaseModel):
    id: str
    title: str
    description: str
    status: str
    start_date: date
    end_date: date
    results_available_until: str | None = None
    viewer: ViewerOut | None = None
    participants: list[ParticipantOut] = []
    pending_join_requests: list[JoinRequestOut] = []


class ChallengePreviewResponse(BaseModel):
    id: str
    title: str
    description: str
    status: str
    start_date: date
    end_date: date
    participant_count: int


class CredentialResponse(BaseModel):
    """Returned exactly once. The client must store participant_token securely; the server keeps only a hash."""

    challenge_id: str
    invite_code: str | None = None
    participant_id: str
    participant_token: str
    request_id: str | None = None
    challenge: ChallengeDetailResponse
