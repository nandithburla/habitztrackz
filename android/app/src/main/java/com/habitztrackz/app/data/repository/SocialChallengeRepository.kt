package com.habitztrackz.app.data.repository

import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.mapper.toDomain
import com.habitztrackz.app.data.local.mapper.toEntity
import com.habitztrackz.app.data.remote.CreateSocialChallengeRequest
import com.habitztrackz.app.data.remote.JoinRequestDecisionBody
import com.habitztrackz.app.data.remote.SocialChallengeApi
import com.habitztrackz.app.data.remote.SocialChallengeDetailDto
import com.habitztrackz.app.data.remote.SubmitJoinRequestBody
import com.habitztrackz.app.data.remote.UpdateProgressBody
import com.habitztrackz.app.domain.engine.ChallengeProgressEngine
import com.habitztrackz.app.domain.model.ChallengeStatus
import com.habitztrackz.app.domain.model.SocialChallenge
import com.habitztrackz.app.domain.model.SocialJoinRequest
import com.habitztrackz.app.domain.model.SocialParticipant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Isolated Social Challenge repository.
 * - Never transmits personal habit names, notes, journals, photos, or private history.
 * - Transmits ONLY anonymous participant ID, chosen display name, and progress percentage (0..100).
 * - Caches state in Room so offline users can still view last known standings without crashes.
 */
@Singleton
class SocialChallengeRepository @Inject constructor(
    private val api: SocialChallengeApi,
    private val db: HabitzDatabase,
    private val habitRepository: HabitRepository
) {
    fun observeCachedChallenges(): Flow<List<SocialChallenge>> =
        db.socialChallengeDao().observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun createSocialChallenge(
        title: String,
        description: String,
        startDate: LocalDate,
        endDate: LocalDate,
        linkedHabitId: Long?
    ): Result<SocialChallenge> = runCatching {
        val profile = habitRepository.ensureLocalProfile()
        val displayName = profile.socialDisplayName.ifBlank { profile.displayName.ifBlank { "Challenger" } }
        val created = api.createChallenge(
            CreateSocialChallengeRequest(
                title = title.trim(),
                description = description.trim(),
                startDate = startDate.toString(),
                endDate = endDate.toString(),
                creatorParticipantId = profile.anonymousSocialId,
                creatorDisplayName = displayName
            )
        )
        val challenge = SocialChallenge(
            serverId = created.id,
            inviteCode = created.inviteCode,
            title = created.title,
            description = created.description,
            isCreator = true,
            creatorToken = created.creatorToken,
            linkedHabitId = linkedHabitId,
            status = parseStatus(created.status),
            startDateIso = created.startDate,
            endDateIso = created.endDate,
            myProgressPercent = 0.0,
            participants = listOf(
                SocialParticipant(
                    participantId = profile.anonymousSocialId,
                    displayName = displayName,
                    progressPercent = 0.0,
                    isCreator = true
                )
            ),
            pendingJoinRequests = emptyList(),
            lastSyncedAtEpochMs = System.currentTimeMillis()
        )
        db.socialChallengeDao().upsert(challenge.toEntity())
        challenge
    }

    suspend fun previewChallengeByCode(inviteCode: String): Result<SocialChallengeDetailDto> = runCatching {
        api.previewByInviteCode(inviteCode.trim().uppercase())
    }

    suspend fun requestToJoinByCode(
        inviteCode: String,
        linkedHabitId: Long?
    ): Result<SocialChallenge> = runCatching {
        val profile = habitRepository.ensureLocalProfile()
        val displayName = profile.socialDisplayName.ifBlank { profile.displayName.ifBlank { "Participant" } }
        val preview = api.previewByInviteCode(inviteCode.trim().uppercase())
        api.submitJoinRequest(
            challengeId = preview.id,
            body = SubmitJoinRequestBody(
                participantId = profile.anonymousSocialId,
                displayName = displayName
            )
        )
        val local = preview.toSocialChallenge(
            isCreator = false,
            creatorToken = null,
            linkedHabitId = linkedHabitId,
            myParticipantId = profile.anonymousSocialId
        )
        db.socialChallengeDao().upsert(local.toEntity())
        local
    }

    suspend fun refreshChallenge(serverId: String): Result<SocialChallenge> = runCatching {
        val existing = db.socialChallengeDao().getById(serverId)?.toDomain()
            ?: error("Challenge not found locally")
        val profile = habitRepository.ensureLocalProfile()
        val remote = api.getChallengeDetail(serverId, existing.creatorToken)
        val merged = remote.toSocialChallenge(
            isCreator = existing.isCreator,
            creatorToken = existing.creatorToken,
            linkedHabitId = existing.linkedHabitId,
            myParticipantId = profile.anonymousSocialId
        )
        db.socialChallengeDao().upsert(merged.toEntity())
        merged
    }

    suspend fun linkLocalHabit(serverId: String, habitId: Long?) {
        val existing = db.socialChallengeDao().getById(serverId)?.toDomain() ?: return
        db.socialChallengeDao().upsert(existing.copy(linkedHabitId = habitId).toEntity())
    }

    /**
     * Computes progress % of the linked local habit and transmits ONLY that numeric percentage.
     */
    suspend fun syncMyProgress(serverId: String, today: LocalDate): Result<SocialChallenge> = runCatching {
        val existing = db.socialChallengeDao().getById(serverId)?.toDomain()
            ?: error("Challenge not found locally")
        val linkedId = existing.linkedHabitId ?: error("Link a local habit first to sync progress.")
        val habit = db.habitDao().getHabitById(linkedId)?.toDomain() ?: error("Linked habit no longer exists.")
        val versions = db.habitScheduleDao().getVersionsForHabit(linkedId).map { it.toDomain() }
        val records = db.habitRecordDao().getRecordsForHabit(linkedId).map { it.toDomain() }
        val startDate = LocalDate.parse(existing.startDateIso)
        val endDate = LocalDate.parse(existing.endDateIso)

        val percent = ChallengeProgressEngine.computeSocialProgressPercent(
            habit = habit,
            versions = versions,
            records = records,
            startDate = startDate,
            endDate = endDate,
            today = today
        )

        val profile = habitRepository.ensureLocalProfile()
        val remote = api.updateProgress(
            challengeId = serverId,
            body = UpdateProgressBody(
                participantId = profile.anonymousSocialId,
                progressPercent = percent
            )
        )
        val updated = remote.toSocialChallenge(
            isCreator = existing.isCreator,
            creatorToken = existing.creatorToken,
            linkedHabitId = existing.linkedHabitId,
            myParticipantId = profile.anonymousSocialId
        ).copy(myProgressPercent = percent)
        db.socialChallengeDao().upsert(updated.toEntity())
        updated
    }

    suspend fun decideJoinRequest(
        serverId: String,
        requestId: String,
        approve: Boolean
    ): Result<SocialChallenge> = runCatching {
        val existing = db.socialChallengeDao().getById(serverId)?.toDomain()
            ?: error("Challenge not found")
        val token = existing.creatorToken ?: error("Only the creator can approve or reject requests.")
        val profile = habitRepository.ensureLocalProfile()
        val remote = api.decideJoinRequest(serverId, requestId, token, JoinRequestDecisionBody(approve))
        val updated = remote.toSocialChallenge(true, token, existing.linkedHabitId, profile.anonymousSocialId)
        db.socialChallengeDao().upsert(updated.toEntity())
        updated
    }

    suspend fun removeParticipant(serverId: String, participantId: String): Result<Unit> = runCatching {
        val existing = db.socialChallengeDao().getById(serverId)?.toDomain()
            ?: error("Challenge not found")
        val profile = habitRepository.ensureLocalProfile()
        api.removeParticipant(
            challengeId = serverId,
            participantId = participantId,
            creatorToken = existing.creatorToken,
            requesterParticipantId = profile.anonymousSocialId
        )
        if (participantId == profile.anonymousSocialId) {
            db.socialChallengeDao().deleteById(serverId)
        } else {
            refreshChallenge(serverId)
        }
    }

    suspend fun terminateEarly(serverId: String): Result<SocialChallenge> = runCatching {
        val existing = db.socialChallengeDao().getById(serverId)?.toDomain()
            ?: error("Challenge not found")
        val token = existing.creatorToken ?: error("Only the creator can end a challenge early.")
        val profile = habitRepository.ensureLocalProfile()
        val remote = api.terminateEarly(serverId, token)
        val updated = remote.toSocialChallenge(true, token, existing.linkedHabitId, profile.anonymousSocialId)
        db.socialChallengeDao().upsert(updated.toEntity())
        updated
    }

    suspend fun removeLocalCache(serverId: String) {
        db.socialChallengeDao().deleteById(serverId)
    }

    private fun SocialChallengeDetailDto.toSocialChallenge(
        isCreator: Boolean,
        creatorToken: String?,
        linkedHabitId: Long?,
        myParticipantId: String
    ): SocialChallenge {
        val mappedParticipants = participants.map {
            SocialParticipant(
                participantId = it.participantId,
                displayName = it.displayName,
                progressPercent = it.progressPercent,
                isCreator = it.isCreator,
                updatedAtIso = it.updatedAt
            )
        }.sortedByDescending { it.progressPercent }

        val myProgress = mappedParticipants.firstOrNull { it.participantId == myParticipantId }?.progressPercent ?: 0.0

        return SocialChallenge(
            serverId = id,
            inviteCode = inviteCode,
            title = title,
            description = description,
            isCreator = isCreator,
            creatorToken = creatorToken,
            linkedHabitId = linkedHabitId,
            status = parseStatus(status),
            startDateIso = startDate,
            endDateIso = endDate,
            myProgressPercent = myProgress,
            participants = mappedParticipants,
            pendingJoinRequests = pendingJoinRequests.map {
                SocialJoinRequest(it.requestId, it.participantId, it.displayName, it.requestedAt)
            },
            lastSyncedAtEpochMs = System.currentTimeMillis()
        )
    }

    private fun parseStatus(raw: String): ChallengeStatus =
        runCatching { ChallengeStatus.valueOf(raw.uppercase()) }.getOrDefault(ChallengeStatus.ACTIVE)
}
