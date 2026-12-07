from typing import List
from pydantic import BaseModel, Field


class CreateChallengeRequest(BaseModel):
    title: str = Field(..., min_length=2, max_length=120)
    description: str = Field(default="", max_length=500)
    start_date: str
    end_date: str
    creator_participant_id: str = Field(..., min_length=6, max_length=64)
    creator_display_name: str = Field(..., min_length=1, max_length=64)


class CreateChallengeResponse(BaseModel):
    id: str
    invite_code: str
    creator_token: str
    title: str
    description: str
    status: str
    start_date: str
    end_date: str


class ParticipantOut(BaseModel):
    participant_id: str
    display_name: str
    progress_percent: float
    is_creator: bool
    updated_at: str


class JoinRequestOut(BaseModel):
    request_id: str
    participant_id: str
    display_name: str
    requested_at: str


class ChallengeDetailResponse(BaseModel):
    id: str
    invite_code: str
    title: str
    description: str
    status: str
    start_date: str
    end_date: str
    participants: List[ParticipantOut] = []
    pending_join_requests: List[JoinRequestOut] = []


class SubmitJoinRequest(BaseModel):
    participant_id: str = Field(..., min_length=6, max_length=64)
    display_name: str = Field(..., min_length=1, max_length=64)


class JoinRequestDecision(BaseModel):
    approve: bool


class UpdateProgressRequest(BaseModel):
    participant_id: str = Field(..., min_length=6, max_length=64)
    progress_percent: float = Field(..., ge=0.0, le=100.0)


class AppUpdateReleaseOut(BaseModel):
    version_code: int
    version_name: str
    release_notes: str
    apk_url: str
    apk_size_bytes: int
    sha256: str
    signing_cert_sha256: str
    min_sdk: int = 28
    published_at: str
