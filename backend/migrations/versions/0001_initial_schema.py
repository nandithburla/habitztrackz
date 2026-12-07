"""Initial social challenge schema (hashed credentials, per-day progress, retention).

Revision ID: 0001_initial
Revises:
Create Date: 2026-12-08
"""

from typing import Sequence, Union

import sqlalchemy as sa
from alembic import op

revision: str = "0001_initial"
down_revision: Union[str, None] = None
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    op.create_table(
        "social_challenges",
        sa.Column("id", sa.String(length=36), primary_key=True),
        sa.Column("invite_code_hash", sa.String(length=64), nullable=False),
        sa.Column("title", sa.String(length=80), nullable=False),
        sa.Column("description", sa.Text(), nullable=False),
        sa.Column("status", sa.String(length=16), nullable=False),
        sa.Column("start_date", sa.Date(), nullable=False),
        sa.Column("end_date", sa.Date(), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("ended_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("purge_after", sa.DateTime(timezone=True), nullable=True),
    )
    op.create_index("ix_social_challenges_invite_code_hash", "social_challenges", ["invite_code_hash"], unique=True)
    op.create_index("ix_social_challenges_purge_after", "social_challenges", ["purge_after"])

    op.create_table(
        "social_participants",
        sa.Column("id", sa.Integer(), primary_key=True, autoincrement=True),
        sa.Column(
            "challenge_id",
            sa.String(length=36),
            sa.ForeignKey("social_challenges.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column("public_id", sa.String(length=32), nullable=False),
        sa.Column("token_hash", sa.String(length=64), nullable=False),
        sa.Column("display_name", sa.String(length=40), nullable=False),
        sa.Column("is_creator", sa.Boolean(), nullable=False),
        sa.Column("progress_percent", sa.Float(), nullable=False),
        sa.Column("last_progress_day", sa.Date(), nullable=True),
        sa.Column("last_progress_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("joined_at", sa.DateTime(timezone=True), nullable=False),
        sa.UniqueConstraint("challenge_id", "public_id", name="uq_participant_public_id"),
    )
    op.create_index("ix_social_participants_challenge_id", "social_participants", ["challenge_id"])
    op.create_index("ix_social_participants_token_hash", "social_participants", ["token_hash"], unique=True)

    op.create_table(
        "social_join_requests",
        sa.Column("id", sa.String(length=36), primary_key=True),
        sa.Column(
            "challenge_id",
            sa.String(length=36),
            sa.ForeignKey("social_challenges.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column("public_id", sa.String(length=32), nullable=False),
        sa.Column("token_hash", sa.String(length=64), nullable=False),
        sa.Column("display_name", sa.String(length=40), nullable=False),
        sa.Column("status", sa.String(length=16), nullable=False),
        sa.Column("requested_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("decided_at", sa.DateTime(timezone=True), nullable=True),
    )
    op.create_index("ix_social_join_requests_challenge_id", "social_join_requests", ["challenge_id"])
    op.create_index("ix_social_join_requests_token_hash", "social_join_requests", ["token_hash"], unique=True)

    op.create_table(
        "social_progress_entries",
        sa.Column("id", sa.Integer(), primary_key=True, autoincrement=True),
        sa.Column(
            "participant_id",
            sa.Integer(),
            sa.ForeignKey("social_participants.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column("day", sa.Date(), nullable=False),
        sa.Column("progress_percent", sa.Float(), nullable=False),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.UniqueConstraint("participant_id", "day", name="uq_progress_participant_day"),
    )
    op.create_index("ix_social_progress_entries_participant_id", "social_progress_entries", ["participant_id"])


def downgrade() -> None:
    op.drop_table("social_progress_entries")
    op.drop_table("social_join_requests")
    op.drop_table("social_participants")
    op.drop_table("social_challenges")
