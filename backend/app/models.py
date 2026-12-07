from datetime import datetime, timezone
from sqlalchemy import Boolean, Column, DateTime, Float, ForeignKey, Integer, String, Text, UniqueConstraint
from sqlalchemy.orm import relationship
from app.database import Base


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


class SocialChallengeModel(Base):
    """
    Stores ONLY anonymous social challenge metadata.
    Never stores personal habit names, journal entries, notes, or private histories.
    """
    __tablename__ = "social_challenges"

    id = Column(String(36), primary_key=True)
    invite_code = Column(String(16), unique=True, nullable=False, index=True)
    title = Column(String(120), nullable=False)
    description = Column(Text, default="", nullable=False)
    status = Column(String(24), default="ACTIVE", nullable=False)  # ACTIVE, COMPLETED, TERMINATED
    start_date = Column(String(16), nullable=False)
    end_date = Column(String(16), nullable=False)
    creator_participant_id = Column(String(64), nullable=False)
    creator_token_hash = Column(String(64), nullable=False)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)

    participants = relationship(
        "SocialParticipantModel",
        back_populates="challenge",
        cascade="all, delete-orphan"
    )
    join_requests = relationship(
        "SocialJoinRequestModel",
        back_populates="challenge",
        cascade="all, delete-orphan"
    )


class SocialParticipantModel(Base):
    __tablename__ = "social_participants"
    __table_args__ = (
        UniqueConstraint("challenge_id", "participant_id", name="uq_challenge_participant"),
    )

    id = Column(Integer, primary_key=True, autoincrement=True)
    challenge_id = Column(String(36), ForeignKey("social_challenges.id", ondelete="CASCADE"), nullable=False, index=True)
    participant_id = Column(String(64), nullable=False)
    display_name = Column(String(64), nullable=False)
    progress_percent = Column(Float, default=0.0, nullable=False)
    is_creator = Column(Boolean, default=False, nullable=False)
    updated_at = Column(DateTime(timezone=True), default=utcnow, onupdate=utcnow, nullable=False)

    challenge = relationship("SocialChallengeModel", back_populates="participants")


class SocialJoinRequestModel(Base):
    __tablename__ = "social_join_requests"
    __table_args__ = (
        UniqueConstraint("challenge_id", "participant_id", name="uq_challenge_join_req"),
    )

    id = Column(String(36), primary_key=True)
    challenge_id = Column(String(36), ForeignKey("social_challenges.id", ondelete="CASCADE"), nullable=False, index=True)
    participant_id = Column(String(64), nullable=False)
    display_name = Column(String(64), nullable=False)
    status = Column(String(16), default="PENDING", nullable=False)  # PENDING, APPROVED, REJECTED
    requested_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)

    challenge = relationship("SocialChallengeModel", back_populates="join_requests")
