"""
Social challenge API.

Authentication model (no accounts):
  * Creating or joining a challenge returns a per-challenge `participant_token` (256-bit random) exactly once.
  * Every subsequent call sends it as `X-Participant-Token`. The server stores only its SHA-256 hash.
  * Creator-only operations require the token of the participant currently holding the creator role.
  * Leaderboards (display names and progress) are visible only to approved participants of that challenge.
    Pending and rejected requesters see the challenge summary and their own status, never other members.
"""

import uuid
from datetime import UTC, datetime, timedelta

from fastapi import APIRouter, Depends, Header, HTTPException, Response, status
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.config import settings
from app.database import get_db
from app.maintenance import end_challenge, maybe_run_maintenance, refresh_status, utc_today
from app.models import (
    SocialChallengeModel,
    SocialJoinRequestModel,
    SocialParticipantModel,
    SocialProgressEntryModel,
)
from app.schemas import (
    ChallengeDetailResponse,
    ChallengePreviewResponse,
    CreateChallengeRequest,
    CredentialResponse,
    InviteCodeRequest,
    JoinChallengeRequest,
    JoinRequestDecision,
    JoinRequestOut,
    ParticipantOut,
    SubmitProgressRequest,
    TransferCreatorRequest,
    ViewerOut,
)
from app.security import (
    generate_invite_code,
    generate_participant_token,
    generate_public_id,
    hash_secret,
    rate_limit,
)

router = APIRouter(prefix="/api/v1/challenges", tags=["Social Challenges"])

NOT_FOUND = "Challenge not found."


# --------------------------------------------------------------------------------------------------
# Helpers
# --------------------------------------------------------------------------------------------------


class Viewer:
    def __init__(
        self,
        participant: SocialParticipantModel | None = None,
        request: SocialJoinRequestModel | None = None,
    ):
        self.participant = participant
        self.request = request

    @property
    def is_member(self) -> bool:
        return self.participant is not None

    @property
    def is_creator(self) -> bool:
        return self.participant is not None and self.participant.is_creator

    def out(self) -> ViewerOut | None:
        if self.participant is not None:
            return ViewerOut(
                participant_id=self.participant.public_id,
                role="CREATOR" if self.participant.is_creator else "PARTICIPANT",
                last_progress_day=self.participant.last_progress_day,
            )
        if self.request is not None:
            role = "REJECTED" if self.request.status == "REJECTED" else "PENDING"
            return ViewerOut(participant_id=self.request.public_id, role=role)
        return None


def _load_challenge(db: Session, challenge_id: str) -> SocialChallengeModel:
    try:
        uuid.UUID(challenge_id)
    except ValueError:
        raise HTTPException(status_code=404, detail=NOT_FOUND) from None
    ch = db.get(SocialChallengeModel, challenge_id)
    if ch is None:
        raise HTTPException(status_code=404, detail=NOT_FOUND)
    refresh_status(db, ch)
    return ch


def _resolve_viewer(db: Session, ch: SocialChallengeModel, token: str | None) -> Viewer:
    if not token or len(token) > 128:
        return Viewer()
    token_hash = hash_secret(token)
    participant = db.query(SocialParticipantModel).filter_by(challenge_id=ch.id, token_hash=token_hash).first()
    if participant is not None:
        return Viewer(participant=participant)
    req = db.query(SocialJoinRequestModel).filter_by(challenge_id=ch.id, token_hash=token_hash).first()
    if req is not None and req.status != "APPROVED":
        return Viewer(request=req)
    return Viewer()


def _require_member(viewer: Viewer) -> SocialParticipantModel:
    if not viewer.is_member:
        raise HTTPException(status_code=403, detail="A valid participant token for this challenge is required.")
    return viewer.participant  # type: ignore[return-value]


def _require_creator(viewer: Viewer) -> SocialParticipantModel:
    if not viewer.is_creator:
        raise HTTPException(status_code=403, detail="Only the challenge creator can do this.")
    return viewer.participant  # type: ignore[return-value]


def _require_active(ch: SocialChallengeModel) -> None:
    if ch.status != "ACTIVE":
        raise HTTPException(status_code=409, detail="This challenge has ended; results are read-only.")


def _leaderboard(ch: SocialChallengeModel) -> list[ParticipantOut]:
    far_future = datetime.max.replace(tzinfo=UTC)

    def sort_key(p: SocialParticipantModel):
        reached = p.last_progress_at or far_future
        if reached.tzinfo is None:
            reached = reached.replace(tzinfo=UTC)
        return (-round(p.progress_percent, 2), reached, p.display_name.lower(), p.public_id)

    ordered = sorted(ch.participants, key=sort_key)
    out: list[ParticipantOut] = []
    prev_score = None
    rank = 0
    for idx, p in enumerate(ordered, start=1):
        score = round(p.progress_percent, 2)
        if score != prev_score:
            rank = idx
            prev_score = score
        out.append(
            ParticipantOut(
                participant_id=p.public_id,
                display_name=p.display_name,
                progress_percent=score,
                rank=rank,
                is_creator=p.is_creator,
                last_progress_day=p.last_progress_day,
            )
        )
    return out


def _detail(ch: SocialChallengeModel, viewer: Viewer) -> ChallengeDetailResponse:
    # Only approved participants may see other members' names and progress. Anyone holding the invite code
    # can file a join request, so pending requesters must not learn who is in the challenge.
    show_board = viewer.is_member
    pending = []
    if viewer.is_creator:
        pending = [
            JoinRequestOut(
                request_id=r.id,
                participant_id=r.public_id,
                display_name=r.display_name,
                requested_at=r.requested_at.isoformat() if r.requested_at else "",
            )
            for r in sorted(ch.join_requests, key=lambda r: r.requested_at or datetime.min)
            if r.status == "PENDING"
        ]
    return ChallengeDetailResponse(
        id=ch.id,
        title=ch.title,
        description=ch.description,
        status=ch.status,
        start_date=ch.start_date,
        end_date=ch.end_date,
        results_available_until=ch.purge_after.isoformat() if ch.purge_after else None,
        viewer=viewer.out(),
        participants=_leaderboard(ch) if show_board else [],
        pending_join_requests=pending,
    )


def _find_by_invite(db: Session, invite_code: str) -> SocialChallengeModel:
    ch = db.query(SocialChallengeModel).filter_by(invite_code_hash=hash_secret(invite_code)).first()
    if ch is None:
        raise HTTPException(status_code=404, detail="No challenge matches that invite code.")
    refresh_status(db, ch)
    return ch


# --------------------------------------------------------------------------------------------------
# Endpoints
# --------------------------------------------------------------------------------------------------


@router.post(
    "",
    response_model=CredentialResponse,
    status_code=status.HTTP_201_CREATED,
    dependencies=[Depends(rate_limit("create", "rate_limit_create"))],
)
def create_challenge(body: CreateChallengeRequest, db: Session = Depends(get_db)):
    maybe_run_maintenance(db)
    today = utc_today()
    if body.end_date < body.start_date:
        raise HTTPException(status_code=422, detail="end_date must be on or after start_date.")
    if body.start_date < today - timedelta(days=1):
        raise HTTPException(status_code=422, detail="start_date cannot be in the past.")
    if body.start_date > today + timedelta(days=90):
        raise HTTPException(status_code=422, detail="start_date must be within the next 90 days.")
    if (body.end_date - body.start_date).days + 1 > settings.max_challenge_days:
        raise HTTPException(status_code=422, detail=f"Challenges can last at most {settings.max_challenge_days} days.")

    token = generate_participant_token()
    for _ in range(5):
        invite_code = generate_invite_code()
        ch = SocialChallengeModel(
            id=str(uuid.uuid4()),
            invite_code_hash=hash_secret(invite_code),
            title=body.title,
            description=body.description,
            status="ACTIVE",
            start_date=body.start_date,
            end_date=body.end_date,
        )
        creator = SocialParticipantModel(
            public_id=generate_public_id(),
            token_hash=hash_secret(token),
            display_name=body.display_name,
            is_creator=True,
            progress_percent=0.0,
        )
        ch.participants.append(creator)
        db.add(ch)
        try:
            db.commit()
            break
        except IntegrityError:  # astronomically unlikely invite-code collision
            db.rollback()
    else:
        raise HTTPException(status_code=503, detail="Could not allocate an invite code; please retry.")

    db.refresh(ch)
    viewer = Viewer(participant=creator)
    return CredentialResponse(
        challenge_id=ch.id,
        invite_code=invite_code,
        participant_id=creator.public_id,
        participant_token=token,
        challenge=_detail(ch, viewer),
    )


@router.post(
    "/preview",
    response_model=ChallengePreviewResponse,
    dependencies=[Depends(rate_limit("invite", "rate_limit_invite_lookup"))],
)
def preview_by_invite_code(body: InviteCodeRequest, db: Session = Depends(get_db)):
    ch = _find_by_invite(db, body.invite_code)
    return ChallengePreviewResponse(
        id=ch.id,
        title=ch.title,
        description=ch.description,
        status=ch.status,
        start_date=ch.start_date,
        end_date=ch.end_date,
        participant_count=len(ch.participants),
    )


@router.post(
    "/join",
    response_model=CredentialResponse,
    status_code=status.HTTP_201_CREATED,
    dependencies=[
        Depends(rate_limit("invite", "rate_limit_invite_lookup")),
        Depends(rate_limit("join", "rate_limit_join")),
    ],
)
def request_to_join(body: JoinChallengeRequest, db: Session = Depends(get_db)):
    ch = _find_by_invite(db, body.invite_code)
    _require_active(ch)
    if len(ch.participants) >= settings.max_participants:
        raise HTTPException(status_code=409, detail="This challenge is full.")
    pending_count = sum(1 for r in ch.join_requests if r.status == "PENDING")
    if pending_count >= settings.max_pending_requests:
        raise HTTPException(status_code=409, detail="Too many pending join requests; try again later.")

    token = generate_participant_token()
    req = SocialJoinRequestModel(
        id=str(uuid.uuid4()),
        challenge_id=ch.id,
        public_id=generate_public_id(),
        token_hash=hash_secret(token),
        display_name=body.display_name,
        status="PENDING",
    )
    db.add(req)
    db.commit()
    db.refresh(ch)
    return CredentialResponse(
        challenge_id=ch.id,
        participant_id=req.public_id,
        participant_token=token,
        request_id=req.id,
        challenge=_detail(ch, Viewer(request=req)),
    )


@router.get("/{challenge_id}", response_model=ChallengeDetailResponse)
def get_challenge(
    challenge_id: str,
    x_participant_token: str | None = Header(default=None),
    db: Session = Depends(get_db),
):
    maybe_run_maintenance(db)
    ch = _load_challenge(db, challenge_id)
    viewer = _resolve_viewer(db, ch, x_participant_token)
    if viewer.participant is None and viewer.request is None:
        # Do not reveal whether the challenge exists to callers without a credential.
        raise HTTPException(status_code=404, detail=NOT_FOUND)
    return _detail(ch, viewer)


@router.post("/{challenge_id}/join-requests/{request_id}/decision", response_model=ChallengeDetailResponse)
def decide_join_request(
    challenge_id: str,
    request_id: str,
    body: JoinRequestDecision,
    x_participant_token: str | None = Header(default=None),
    db: Session = Depends(get_db),
):
    ch = _load_challenge(db, challenge_id)
    viewer = _resolve_viewer(db, ch, x_participant_token)
    _require_creator(viewer)
    _require_active(ch)

    req = db.query(SocialJoinRequestModel).filter_by(id=request_id, challenge_id=ch.id).first()
    if req is None:
        raise HTTPException(status_code=404, detail="Join request not found.")
    if req.status != "PENDING":
        raise HTTPException(status_code=409, detail=f"Join request was already {req.status.lower()}.")

    req.decided_at = datetime.now(UTC)
    if body.approve:
        if len(ch.participants) >= settings.max_participants:
            raise HTTPException(status_code=409, detail="This challenge is full.")
        req.status = "APPROVED"
        ch.participants.append(
            SocialParticipantModel(
                public_id=req.public_id,
                token_hash=req.token_hash,
                display_name=req.display_name,
                is_creator=False,
                progress_percent=0.0,
            )
        )
    else:
        req.status = "REJECTED"
    db.commit()
    db.refresh(ch)
    return _detail(ch, viewer)


@router.delete("/{challenge_id}/participants/{participant_id}", status_code=status.HTTP_204_NO_CONTENT)
def remove_participant(
    challenge_id: str,
    participant_id: str,
    x_participant_token: str | None = Header(default=None),
    db: Session = Depends(get_db),
):
    """Creator removes another participant, or a participant leaves (participant_id == their own id)."""
    ch = _load_challenge(db, challenge_id)
    viewer = _resolve_viewer(db, ch, x_participant_token)

    # A pending requester may withdraw their own request.
    if viewer.request is not None and viewer.request.public_id == participant_id:
        db.delete(viewer.request)
        db.commit()
        return Response(status_code=204)

    actor = _require_member(viewer)
    target = db.query(SocialParticipantModel).filter_by(challenge_id=ch.id, public_id=participant_id).first()
    if target is None:
        raise HTTPException(status_code=404, detail="Participant not found.")

    is_self = target.id == actor.id
    if not is_self and not actor.is_creator:
        raise HTTPException(status_code=403, detail="Only the creator can remove other participants.")
    if target.is_creator:
        raise HTTPException(
            status_code=409,
            detail="The creator cannot leave. Transfer the creator role first, or end the challenge.",
        )
    # Prevent a removed participant from re-using their old request to rejoin silently.
    db.query(SocialJoinRequestModel).filter_by(challenge_id=ch.id, public_id=target.public_id).delete()
    db.delete(target)
    db.commit()
    return Response(status_code=204)


@router.post("/{challenge_id}/progress", response_model=ChallengeDetailResponse, status_code=status.HTTP_201_CREATED)
def submit_progress(
    challenge_id: str,
    body: SubmitProgressRequest,
    x_participant_token: str | None = Header(default=None),
    db: Session = Depends(get_db),
):
    """
    Records the participant's progress for one day. Rules:
      * one contribution per participant per day (duplicates → 409)
      * day must be "today" for some timezone: [UTC today − 1, UTC today + 1] (older → backdated, 422)
      * day must fall inside the challenge window and never go before the last submitted day
    """
    ch = _load_challenge(db, challenge_id)
    viewer = _resolve_viewer(db, ch, x_participant_token)
    member = _require_member(viewer)
    _require_active(ch)

    today = utc_today()
    if body.day < today - timedelta(days=1):
        raise HTTPException(status_code=422, detail="Backdated progress is not accepted.")
    if body.day > today + timedelta(days=1):
        raise HTTPException(status_code=422, detail="Progress cannot be submitted for a future day.")
    if body.day < ch.start_date or body.day > ch.end_date:
        raise HTTPException(status_code=422, detail="That day is outside the challenge period.")
    if member.last_progress_day is not None and body.day < member.last_progress_day:
        raise HTTPException(status_code=422, detail="Backdated progress is not accepted.")

    exists = db.query(SocialProgressEntryModel).filter_by(participant_id=member.id, day=body.day).first()
    if exists is not None:
        raise HTTPException(status_code=409, detail="Progress for this day has already been submitted.")

    percent = round(min(100.0, max(0.0, float(body.progress_percent))), 2)
    db.add(SocialProgressEntryModel(participant_id=member.id, day=body.day, progress_percent=percent))
    member.progress_percent = percent
    member.last_progress_day = body.day
    member.last_progress_at = datetime.now(UTC)
    try:
        db.commit()
    except IntegrityError:  # concurrent duplicate submission
        db.rollback()
        raise HTTPException(status_code=409, detail="Progress for this day has already been submitted.") from None
    db.refresh(ch)
    return _detail(ch, Viewer(participant=member))


@router.post("/{challenge_id}/transfer-creator", response_model=ChallengeDetailResponse)
def transfer_creator(
    challenge_id: str,
    body: TransferCreatorRequest,
    x_participant_token: str | None = Header(default=None),
    db: Session = Depends(get_db),
):
    ch = _load_challenge(db, challenge_id)
    viewer = _resolve_viewer(db, ch, x_participant_token)
    current = _require_creator(viewer)
    _require_active(ch)
    target = (
        db.query(SocialParticipantModel)
        .filter_by(challenge_id=ch.id, public_id=body.new_creator_participant_id)
        .first()
    )
    if target is None:
        raise HTTPException(status_code=404, detail="Participant not found.")
    if target.id == current.id:
        raise HTTPException(status_code=409, detail="You already hold the creator role.")
    current.is_creator = False
    target.is_creator = True
    db.commit()
    db.refresh(ch)
    return _detail(ch, Viewer(participant=current))


@router.post("/{challenge_id}/terminate", response_model=ChallengeDetailResponse)
def terminate_challenge_early(
    challenge_id: str,
    x_participant_token: str | None = Header(default=None),
    db: Session = Depends(get_db),
):
    ch = _load_challenge(db, challenge_id)
    viewer = _resolve_viewer(db, ch, x_participant_token)
    _require_creator(viewer)
    _require_active(ch)
    end_challenge(ch, "TERMINATED")
    for r in ch.join_requests:
        if r.status == "PENDING":
            r.status = "REJECTED"
            r.decided_at = datetime.now(UTC)
    db.commit()
    db.refresh(ch)
    return _detail(ch, viewer)
