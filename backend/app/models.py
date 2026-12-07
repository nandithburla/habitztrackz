"""
Database models for optional social challenges.

Privacy contract: this database stores ONLY challenge metadata chosen to be shared (title, description,
dates), per-challenge random participant IDs, chosen display names and numeric progress percentages.
It never stores habit names, habit history, journal entries, notes, photos or analytics.
Credentials (invite codes, participant tokens) are stored as SHA-256 hashes only.
"""

from datetime import UTC, datetime

from sqlalchemy import (
    Boolean,
    Column,
    Date,
    DateTime,
    Float,
    ForeignKey,
    Integer,
    String,
    Text,
    UniqueConstraint,
)
from sqlalchemy.orm import relationship

from app.database import Base


def utcnow() -> datetime:
    return datetime.now(UTC)


class SocialChallengeModel(Base):
    __tablename__ = "social_challenges"

    id = Column(String(36), primary_key=True)
    invite_code_hash = Column(String(64), unique=True, nullable=False, index=True)
    title = Column(String(80), nullable=False)
    description = Column(Text, default="", nullable=False)
    status = Column(String(16), default="ACTIVE", nullable=False)  # ACTIVE | COMPLETED | TERMINATED
    start_date = Column(Date, nullable=False)
    end_date = Column(Date, nullable=False)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)
    ended_at = Column(DateTime(timezone=True), nullable=True)
    purge_after = Column(DateTime(timezone=True), nullable=True, index=True)

    participants = relationship(
        "SocialParticipantModel", back_populates="challenge", cascade="all, delete-orphan", passive_deletes=True
    )
    join_requests = relationship(
        "SocialJoinRequestModel", back_populates="challenge", cascade="all, delete-orphan", passive_deletes=True
    )


class SocialParticipantModel(Base):
    __tablename__ = "social_participants"
    __table_args__ = (UniqueConstraint("challenge_id", "public_id", name="uq_participant_public_id"),)

    id = Column(Integer, primary_key=True, autoincrement=True)
    challenge_id = Column(
        String(36), ForeignKey("social_challenges.id", ondelete="CASCADE"), nullable=False, index=True
    )
    public_id = Column(String(32), nullable=False)
    token_hash = Column(String(64), nullable=False, unique=True, index=True)
    display_name = Column(String(40), nullable=False)
    is_creator = Column(Boolean, default=False, nullable=False)
    progress_percent = Column(Float, default=0.0, nullable=False)
    last_progress_day = Column(Date, nullable=True)
    last_progress_at = Column(DateTime(timezone=True), nullable=True)
    joined_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)

    challenge = relationship("SocialChallengeModel", back_populates="participants")
    progress_entries = relationship(
        "SocialProgressEntryModel", back_populates="participant", cascade="all, delete-orphan", passive_deletes=True
    )


class SocialJoinRequestModel(Base):
    __tablename__ = "social_join_requests"

    id = Column(String(36), primary_key=True)
    challenge_id = Column(
        String(36), ForeignKey("social_challenges.id", ondelete="CASCADE"), nullable=False, index=True
    )
    public_id = Column(String(32), nullable=False)
    token_hash = Column(String(64), nullable=False, unique=True, index=True)
    display_name = Column(String(40), nullable=False)
    status = Column(String(16), default="PENDING", nullable=False)  # PENDING | APPROVED | REJECTED
    requested_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)
    decided_at = Column(DateTime(timezone=True), nullable=True)

    challenge = relationship("SocialChallengeModel", back_populates="join_requests")


class SocialProgressEntryModel(Base):
    """One contribution per participant per day; the unique constraint enforces it at the database level."""

    __tablename__ = "social_progress_entries"
    __table_args__ = (UniqueConstraint("participant_id", "day", name="uq_progress_participant_day"),)

    id = Column(Integer, primary_key=True, autoincrement=True)
    participant_id = Column(
        Integer, ForeignKey("social_participants.id", ondelete="CASCADE"), nullable=False, index=True
    )
    day = Column(Date, nullable=False)
    progress_percent = Column(Float, nullable=False)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)

    participant = relationship("SocialParticipantModel", back_populates="progress_entries")
