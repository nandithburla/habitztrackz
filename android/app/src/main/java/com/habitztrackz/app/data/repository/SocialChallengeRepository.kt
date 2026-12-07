package com.habitztrackz.app.data.repository

import com.habitztrackz.app.BuildConfig
import com.habitztrackz.app.core.security.CredentialCipher
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.mapper.toDomain
import com.habitztrackz.app.data.local.mapper.toEntity
import com.habitztrackz.app.data.remote.CreateSocialChallengeRequest
import com.habitztrackz.app.data.remote.InviteCodeBody
import com.habitztrackz.app.data.remote.JoinChallengeBody
import com.habitztrackz.app.data.remote.JoinRequestDecisionBody
import com.habitztrackz.app.data.remote.SocialChallengeApi
import com.habitztrackz.app.data.remote.SocialChallengeDetailDto
import com.habitztrackz.app.data.remote.SocialChallengePreviewDto
import com.habitztrackz.app.data.remote.SubmitProgressBody
import com.habitztrackz.app.data.remote.TransferCreatorBody
import com.habitztrackz.app.domain.engine.ChallengeProgressEngine
import com.habitztrackz.app.domain.model.ChallengeStatus
import com.habitztrackz.app.domain.model.SocialChallenge
import com.habitztrackz.app.domain.model.SocialJoinRequest
import com.habitztrackz.app.domain.model.SocialMembership
import com.habitztrackz.app.domain.model.SocialParticipant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** User-facing failure for social operations. Personal tracking is never affected by these errors. */
class SocialException(message: String, val httpCode: Int? = null) : Exception(message)

/**
 * Isolated Social Challenge repository.
 * - Transmits ONLY: challenge title/description/dates, a chosen display name and a progress percentage.
 * - Never transmits habit names, notes, journals, photos or private history.
 * - Participant credentials are stored encrypted with an Android Keystore key ([CredentialCipher]).
 * - Caches state in Room so standings remain viewable offline.
 */
@Singleton
class SocialChallengeRepository @Inject constructor(
    private val api: SocialChallengeApi,
    private val db: HabitzDatabase,
    private val habitRepository: HabitRepository,
    private val credentialCipher: CredentialCipher
) {
    val isConfigured: Boolean get() = BuildConfig.SOCIAL_API_BASE_URL.startsWith("https://")

    fun observeCachedChallenges(): Flow<List<SocialChallenge>> =
        db.socialChallengeDao().observeAll().map { list -> list.map { it.toDomain() } }

    private suspend fun displayName(fallback: String): String {
        val profile = habitRepository.ensureLocalProfile()
        return profile.socialDisplayName.ifBlank { profile.displayName.ifBlank { fallback } }.trim().take(40)
    }

    suspend fun createSocialChallenge(
        title: String,
        description: String,
        startDate: LocalDate,
        endDate: LocalDate,
        linkedHabitId: Long?
    ): Result<SocialChallenge> = call {
        val created = api.createChallenge(
            CreateSocialChallengeRequest(
                title = title.trim(),
                description = description.trim(),
                startDate = startDate.toString(),
                endDate = endDate.toString(),
                displayName = displayName("Host")
            )
        )
        val local = created.challenge.toSocialChallenge(
            inviteCode = created.inviteCode.orEmpty(),
            encryptedCredential = credentialCipher.encrypt(created.participantToken),
            linkedHabitId = linkedHabitId,
            fallbackParticipantId = created.participantId
        )
        db.socialChallengeDao().upsert(local.toEntity())
        local
    }

    suspend fun previewChallengeByCode(inviteCode: String): Result<SocialChallengePreviewDto> = call {
        api.preview(InviteCodeBody(normalizeInviteCode(inviteCode)))
    }

    suspend fun requestToJoinByCode(inviteCode: String, linkedHabitId: Long?): Result<SocialChallenge> = call {
        val code = normalizeInviteCode(inviteCode)
        val joined = api.join(JoinChallengeBody(code, displayName("Participant")))
        val local = joined.challenge.toSocialChallenge(
            inviteCode = code,
            encryptedCredential = credentialCipher.encrypt(joined.participantToken),
            linkedHabitId = linkedHabitId,
            fallbackParticipantId = joined.participantId
        )
        db.socialChallengeDao().upsert(local.toEntity())
        local
    }

    suspend fun refreshChallenge(serverId: String): Result<SocialChallenge> = call {
        val existing = cached(serverId)
        val token = tokenFor(existing)
        try {
            val remote = api.getChallengeDetail(serverId, token)
            existing.merge(remote).also { db.socialChallengeDao().upsert(it.toEntity()) }
        } catch (e: HttpException) {
            if (e.code() == 404) {
                // Removed by the creator, request withdrawn, or results deleted after the retention period.
                val gone = existing.copy(membership = SocialMembership.REMOVED, isCreator = false, pendingJoinRequests = emptyList())
                db.socialChallengeDao().upsert(gone.toEntity())
                throw SocialException("This challenge is no longer available to you (removed, or its results expired after 7 days).", 404)
            }
            throw e
        }
    }

    suspend fun linkLocalHabit(serverId: String, habitId: Long?) {
        val existing = db.socialChallengeDao().getById(serverId)?.toDomain() ?: return
        db.socialChallengeDao().upsert(existing.copy(linkedHabitId = habitId).toEntity())
    }

    /** Computes the linked local habit's progress and transmits ONLY that percentage, once per day. */
    suspend fun syncMyProgress(serverId: String, today: LocalDate): Result<SocialChallenge> = call {
        val existing = cached(serverId)
        if (existing.membership == SocialMembership.PENDING) throw SocialException("Your join request has not been approved yet.")
        if (existing.membership != SocialMembership.APPROVED) throw SocialException("You are not a participant in this challenge.")
        if (existing.lastSubmittedDayIso == today.toString()) throw SocialException("Today's progress is already shared. You can share again tomorrow.")
        val linkedId = existing.linkedHabitId ?: throw SocialException("Link a local habit first to share progress.")
        val habit = db.habitDao().getHabitById(linkedId)?.toDomain() ?: throw SocialException("The linked habit no longer exists.")
        val versions = db.habitScheduleDao().getVersionsForHabit(linkedId).map { it.toDomain() }
        val records = db.habitRecordDao().getRecordsForHabit(linkedId).map { it.toDomain() }

        val percent = ChallengeProgressEngine.computeSocialProgressPercent(
            habit = habit,
            versions = versions,
            records = records,
            startDate = LocalDate.parse(existing.startDateIso),
            endDate = LocalDate.parse(existing.endDateIso),
            today = today
        ).coerceIn(0.0, 100.0)

        val remote = try {
            api.submitProgress(serverId, tokenFor(existing), SubmitProgressBody(today.toString(), percent))
        } catch (e: HttpException) {
            if (e.code() == 409 && existing.status == ChallengeStatus.ACTIVE) {
                db.socialChallengeDao().upsert(existing.copy(lastSubmittedDayIso = today.toString()).toEntity())
            }
            throw e
        }
        existing.merge(remote).copy(myProgressPercent = percent, lastSubmittedDayIso = today.toString())
            .also { db.socialChallengeDao().upsert(it.toEntity()) }
    }

    suspend fun decideJoinRequest(serverId: String, requestId: String, approve: Boolean): Result<SocialChallenge> = call {
        val existing = cached(serverId)
        if (!existing.isCreator) throw SocialException("Only the challenge creator can approve or decline requests.")
        val remote = api.decideJoinRequest(serverId, requestId, tokenFor(existing), JoinRequestDecisionBody(approve))
        existing.merge(remote).also { db.socialChallengeDao().upsert(it.toEntity()) }
    }

    /** Creator removes another participant; or the user leaves / withdraws their own request. */
    suspend fun removeParticipant(serverId: String, participantId: String): Result<Unit> = call {
        val existing = cached(serverId)
        val response = api.removeParticipant(serverId, participantId, tokenFor(existing))
        if (!response.isSuccessful) throw HttpException(response)
        if (participantId == existing.myParticipantId) {
            db.socialChallengeDao().deleteById(serverId)
        } else {
            refreshChallenge(serverId).getOrThrow()
        }
    }

    suspend fun leaveChallenge(serverId: String): Result<Unit> {
        val existing = db.socialChallengeDao().getById(serverId)?.toDomain()
            ?: return Result.failure(SocialException("Challenge not found on this device."))
        if (existing.membership == SocialMembership.REJECTED || existing.membership == SocialMembership.REMOVED) {
            db.socialChallengeDao().deleteById(serverId)
            return Result.success(Unit)
        }
        val myId = existing.myParticipantId ?: return Result.failure(SocialException("Missing participant ID."))
        return removeParticipant(serverId, myId)
    }

    suspend fun transferCreator(serverId: String, newCreatorParticipantId: String): Result<SocialChallenge> = call {
        val existing = cached(serverId)
        if (!existing.isCreator) throw SocialException("Only the creator can hand over the creator role.")
        val remote = api.transferCreator(serverId, tokenFor(existing), TransferCreatorBody(newCreatorParticipantId))
        existing.merge(remote).also { db.socialChallengeDao().upsert(it.toEntity()) }
    }

    suspend fun terminateEarly(serverId: String): Result<SocialChallenge> = call {
        val existing = cached(serverId)
        if (!existing.isCreator) throw SocialException("Only the creator can end a challenge early.")
        val remote = api.terminateEarly(serverId, tokenFor(existing))
        existing.merge(remote).also { db.socialChallengeDao().upsert(it.toEntity()) }
    }

    suspend fun removeLocalCache(serverId: String) {
        db.socialChallengeDao().deleteById(serverId)
    }

    // ------------------------------------------------------------------ internals

    private suspend fun cached(serverId: String): SocialChallenge =
        db.socialChallengeDao().getById(serverId)?.toDomain() ?: throw SocialException("Challenge not found on this device.")

    private fun tokenFor(challenge: SocialChallenge): String =
        credentialCipher.decrypt(challenge.encryptedCredential)
            ?: throw SocialException("This device's access to the challenge was lost (security key reset). Leave and re-join it.")

    private suspend fun <T> call(block: suspend () -> T): Result<T> {
        if (!isConfigured) {
            return Result.failure(SocialException("Social challenges are not available in this build. Personal tracking works fully offline."))
        }
        return try {
            Result.success(block())
        } catch (e: SocialException) {
            Result.failure(e)
        } catch (e: HttpException) {
            Result.failure(SocialException(friendlyHttpMessage(e), e.code()))
        } catch (e: IOException) {
            Result.failure(SocialException("You're offline or the challenge server is waking up. Try again in a minute — your habits are unaffected."))
        } catch (e: Exception) {
            Result.failure(SocialException("Something went wrong with the challenge server."))
        }
    }

    private fun friendlyHttpMessage(e: HttpException): String {
        val detail = runCatching {
            val body = e.response()?.errorBody()?.string()?.take(2000) ?: return@runCatching null
            Json.parseToJsonElement(body).jsonObject["detail"]?.jsonPrimitive?.content
        }.getOrNull()
        return when (e.code()) {
            429 -> "Too many requests. Please wait a minute and try again."
            in 500..599 -> "The challenge server had a problem. Please try again later."
            else -> detail?.take(200) ?: "Request failed (HTTP ${e.code()})."
        }
    }

    private fun normalizeInviteCode(raw: String): String {
        val compact = raw.uppercase().filter { it.isLetterOrDigit() }.removePrefix("HTZ")
        if (compact.length != 12) throw SocialException("Invite codes look like HTZ-XXXX-XXXX-XXXX.")
        return "HTZ-${compact.substring(0, 4)}-${compact.substring(4, 8)}-${compact.substring(8, 12)}"
    }

    private fun SocialChallengeDetailDto.toSocialChallenge(
        inviteCode: String,
        encryptedCredential: String,
        linkedHabitId: Long?,
        fallbackParticipantId: String
    ): SocialChallenge = SocialChallenge(
        serverId = id,
        inviteCode = inviteCode,
        title = title,
        description = description,
        isCreator = false,
        encryptedCredential = encryptedCredential,
        myParticipantId = fallbackParticipantId,
        linkedHabitId = linkedHabitId,
        startDateIso = startDate,
        endDateIso = endDate
    ).merge(this)

    /** Applies server state to the local cached challenge, keeping local-only fields (credential, linked habit, invite code). */
    private fun SocialChallenge.merge(remote: SocialChallengeDetailDto): SocialChallenge {
        val viewer = remote.viewer
        val membership = when (viewer?.role) {
            "CREATOR", "PARTICIPANT" -> SocialMembership.APPROVED
            "PENDING" -> SocialMembership.PENDING
            "REJECTED" -> SocialMembership.REJECTED
            else -> membership
        }
        val myId = viewer?.participantId ?: myParticipantId
        val board = remote.participants.map {
            SocialParticipant(
                participantId = it.participantId,
                displayName = it.displayName,
                progressPercent = it.progressPercent,
                isCreator = it.isCreator,
                updatedAtIso = it.lastProgressDay.orEmpty(),
                rank = it.rank
            )
        }
        return copy(
            title = remote.title,
            description = remote.description,
            isCreator = viewer?.role == "CREATOR",
            myParticipantId = myId,
            membership = membership,
            lastSubmittedDayIso = viewer?.lastProgressDay ?: lastSubmittedDayIso,
            status = parseStatus(remote.status),
            startDateIso = remote.startDate,
            endDateIso = remote.endDate,
            myProgressPercent = board.firstOrNull { it.participantId == myId }?.progressPercent ?: myProgressPercent,
            participants = board,
            pendingJoinRequests = remote.pendingJoinRequests.map {
                SocialJoinRequest(it.requestId, it.participantId, it.displayName, it.requestedAt)
            },
            lastSyncedAtEpochMs = System.currentTimeMillis()
        )
    }

    private fun parseStatus(raw: String): ChallengeStatus =
        runCatching { ChallengeStatus.valueOf(raw.uppercase()) }.getOrDefault(ChallengeStatus.ACTIVE)
}
