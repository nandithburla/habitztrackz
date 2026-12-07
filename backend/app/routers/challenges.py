import hashlib
import secrets
import uuid
from datetime import datetime, timezone
from typing import Optional
from fastapi import APIRouter, Depends, Header, HTTPException, status
from sqlalchemy.orm import Session

from app.database import get_db
from app.models import SocialChallengeModel, SocialJoinRequestModel, SocialParticipantModel
from app.schemas import (
    ChallengeDetailResponse,
    CreateChallengeRequest,
    CreateChallengeResponse,
    JoinRequestDecision,
    JoinRequestOut,
    ParticipantOut,
    SubmitJoinRequest,
    UpdateProgressRequest,
)

router = APIRouter(prefix="/api/v1/challenges", tags=["Social Challenges"])


def _hash_token(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def _generate_invite_code(db: Session) -> str:
    alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    for _ in range(10):
        code = "HTZ-" + "".join(secrets.choice(alphabet) for _ in range(5))
        exists = db.query(SocialChallengeModel).filter_by(invite_code=code).first()
        if not exists:
            return code
    return "HTZ-" + uuid.uuid4().hex[:6].upper()


def _serialize_challenge(
    ch: SocialChallengeModel,
    include_pending_requests: bool = False
) -> ChallengeDetailResponse:
    sorted_participants = sorted(
        ch.participants,
        key=lambda p: (-p.progress_percent, p.display_name.lower())
    )
    pending = []
    if include_pending_requests:
        pending = [
            JoinRequestOut(
                request_id=r.id,
                participant_id=r.participant_id,
                display_name=r.display_name,
                requested_at=r.requested_at.isoformat() if r.requested_at else ""
            )
            for r in ch.join_requests
            if r.status == "PENDING"
        ]

    return ChallengeDetailResponse(
        id=ch.id,
        invite_code=ch.invite_code,
        title=ch.title,
        description=ch.description,
        status=ch.status,
        start_date=ch.start_date,
        end_date=ch.end_date,
        participants=[
            ParticipantOut(
                participant_id=p.participant_id,
                display_name=p.display_name,
                progress_percent=round(p.progress_percent, 2),
                is_creator=p.is_creator,
                updated_at=p.updated_at.isoformat() if p.updated_at else ""
            )
            for p in sorted_participants
        ],
        pending_join_requests=pending,
    )


def _verify_creator(ch: SocialChallengeModel, creator_token: Optional[str]) -> bool:
    if not creator_token:
        return False
    return secrets.compare_digest(ch.creator_token_hash, _hash_token(creator_token))


@router.post("", response_model=CreateChallengeResponse, status_code=status.HTTP_201_CREATED)
def create_challenge(body: CreateChallengeRequest, db: Session = Depends(get_db)):
    challenge_id = str(uuid.uuid4())
    invite_code = _generate_invite_code(db)
    raw_creator_token = secrets.token_urlsafe(32)

    challenge = SocialChallengeModel(
        id=challenge_id,
        invite_code=invite_code,
        title=body.title.strip(),
        description=body.description.strip(),
        status="ACTIVE",
        start_date=body.start_date,
        end_date=body.end_date,
        creator_participant_id=body.creator_participant_id,
        creator_token_hash=_hash_token(raw_creator_token),
    )
    creator_participant = SocialParticipantModel(
        challenge_id=challenge_id,
        participant_id=body.creator_participant_id,
        display_name=body.creator_display_name.strip(),
        progress_percent=0.0,
        is_creator=True,
    )
    db.add(challenge)
    db.add(creator_participant)
    db.commit()
    db.refresh(challenge)

    return CreateChallengeResponse(
        id=challenge.id,
        invite_code=challenge.invite_code,
        creator_token=raw_creator_token,
        title=challenge.title,
        description=challenge.description,
        status=challenge.status,
        start_date=challenge.start_date,
        end_date=challenge.end_date,
    )


@router.get("/by-code/{invite_code}", response_model=ChallengeDetailResponse)
def preview_by_invite_code(invite_code: str, db: Session = Depends(get_db)):
    ch = db.query(SocialChallengeModel).filter_by(invite_code=invite_code.strip().upper()).first()
    if not ch:
        raise HTTPException(status_code=404, detail="Challenge not found for that invite code.")
    return _serialize_challenge(ch, include_pending_requests=False)


@router.get("/{challenge_id}", response_model=ChallengeDetailResponse)
def get_challenge(
    challenge_id: str,
    x_creator_token: Optional[str] = Header(default=None),
    db: Session = Depends(get_db),
):
    ch = db.query(SocialChallengeModel).filter_by(id=challenge_id).first()
    if not ch:
        raise HTTPException(status_code=404, detail="Challenge not found.")
    is_creator = _verify_creator(ch, x_creator_token)
    return _serialize_challenge(ch, include_pending_requests=is_creator)


@router.post("/{challenge_id}/join-requests", response_model=JoinRequestOut, status_code=status.HTTP_201_CREATED)
def submit_join_request(
    challenge_id: str,
    body: SubmitJoinRequest,
    db: Session = Depends(get_db),
):
    ch = db.query(SocialChallengeModel).filter_by(id=challenge_id).first()
    if not ch:
        raise HTTPException(status_code=404, detail="Challenge not found.")
    if ch.status != "ACTIVE":
        raise HTTPException(status_code=400, detail="Challenge is no longer accepting participants.")

    already_member = db.query(SocialParticipantModel).filter_by(
        challenge_id=challenge_id, participant_id=body.participant_id
    ).first()
    if already_member:
        raise HTTPException(status_code=409, detail="Already a participant in this challenge.")

    existing_req = db.query(SocialJoinRequestModel).filter_by(
        challenge_id=challenge_id, participant_id=body.participant_id
    ).first()
    if existing_req:
        existing_req.display_name = body.display_name.strip()
        existing_req.status = "PENDING"
        existing_req.requested_at = datetime.now(timezone.utc)
        db.commit()
        db.refresh(existing_req)
        req = existing_req
    else:
        req = SocialJoinRequestModel(
            id=str(uuid.uuid4()),
            challenge_id=challenge_id,
            participant_id=body.participant_id,
            display_name=body.display_name.strip(),
            status="PENDING",
        )
        db.add(req)
        db.commit()
        db.refresh(req)

    return JoinRequestOut(
        request_id=req.id,
        participant_id=req.participant_id,
        display_name=req.display_name,
        requested_at=req.requested_at.isoformat() if req.requested_at else "",
    )


@router.post("/{challenge_id}/join-requests/{request_id}/decision", response_model=ChallengeDetailResponse)
def decide_join_request(
    challenge_id: str,
    request_id: str,
    body: JoinRequestDecision,
    x_creator_token: str = Header(...),
    db: Session = Depends(get_db),
):
    ch = db.query(SocialChallengeModel).filter_by(id=challenge_id).first()
    if not ch:
        raise HTTPException(status_code=404, detail="Challenge not found.")
    if not _verify_creator(ch, x_creator_token):
        raise HTTPException(status_code=403, detail="Invalid creator token.")

    req = db.query(SocialJoinRequestModel).filter_by(id=request_id, challenge_id=challenge_id).first()
    if not req:
        raise HTTPException(status_code=404, detail="Join request not found.")

    if body.approve:
        req.status = "APPROVED"
        existing = db.query(SocialParticipantModel).filter_by(
            challenge_id=challenge_id, participant_id=req.participant_id
        ).first()
        if not existing:
            db.add(
                SocialParticipantModel(
                    challenge_id=challenge_id,
                    participant_id=req.participant_id,
                    display_name=req.display_name,
                    progress_percent=0.0,
                    is_creator=False,
                )
            )
    else:
        req.status = "REJECTED"

    db.commit()
    db.refresh(ch)
    return _serialize_challenge(ch, include_pending_requests=True)


@router.delete("/{challenge_id}/participants/{participant_id}", status_code=status.HTTP_204_NO_CONTENT)
def remove_participant(
    challenge_id: str,
    participant_id: str,
    x_creator_token: Optional[str] = Header(default=None),
    x_participant_id: Optional[str] = Header(default=None),
    db: Session = Depends(get_db),
):
    ch = db.query(SocialChallengeModel).filter_by(id=challenge_id).first()
    if not ch:
        raise HTTPException(status_code=404, detail="Challenge not found.")

    is_creator = _verify_creator(ch, x_creator_token)
    is_self = x_participant_id == participant_id
    if not is_creator and not is_self:
        raise HTTPException(status_code=403, detail="Not authorized to remove this participant.")

    member = db.query(SocialParticipantModel).filter_by(
        challenge_id=challenge_id, participant_id=participant_id
    ).first()
    if not member:
        raise HTTPException(status_code=404, detail="Participant not found.")
    if member.is_creator:
        raise HTTPException(status_code=400, detail="Creator cannot be removed; terminate the challenge instead.")

    db.delete(member)
    db.commit()
    return None


@router.put("/{challenge_id}/progress", response_model=ChallengeDetailResponse)
def update_progress(
    challenge_id: str,
    body: UpdateProgressRequest,
    db: Session = Depends(get_db),
):
    ch = db.query(SocialChallengeModel).filter_by(id=challenge_id).first()
    if not ch:
        raise HTTPException(status_code=404, detail="Challenge not found.")
    if ch.status != "ACTIVE":
        raise HTTPException(status_code=400, detail="Challenge has ended; results are frozen.")

    member = db.query(SocialParticipantModel).filter_by(
        challenge_id=challenge_id, participant_id=body.participant_id
    ).first()
    if not member:
        raise HTTPException(status_code=403, detail="Participant has not been approved for this challenge.")

    member.progress_percent = max(0.0, min(100.0, float(body.progress_percent)))
    member.updated_at = datetime.now(timezone.utc)
    db.commit()
    db.refresh(ch)
    return _serialize_challenge(ch, include_pending_requests=False)


@router.post("/{challenge_id}/terminate", response_model=ChallengeDetailResponse)
def terminate_challenge_early(
    challenge_id: str,
    x_creator_token: str = Header(...),
    db: Session = Depends(get_db),
):
    ch = db.query(SocialChallengeModel).filter_by(id=challenge_id).first()
    if not ch:
        raise HTTPException(status_code=404, detail="Challenge not found.")
    if not _verify_creator(ch, x_creator_token):
        raise HTTPException(status_code=403, detail="Invalid creator token.")

    ch.status = "TERMINATED"
    db.commit()
    db.refresh(ch)
    return _serialize_challenge(ch, include_pending_requests=True)
