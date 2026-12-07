package com.habitztrackz.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

/*
 * Social challenge API (backend/app/routers/challenges.py).
 * Privacy: the only data ever sent is a challenge title/description, dates, a chosen display name and
 * a numeric progress percentage. Habit names, history, notes, journals and photos are never sent.
 */

const val PARTICIPANT_TOKEN_HEADER = "X-Participant-Token"

@Serializable
data class CreateSocialChallengeRequest(
    val title: String,
    val description: String = "",
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    @SerialName("display_name") val displayName: String
)

@Serializable
data class InviteCodeBody(@SerialName("invite_code") val inviteCode: String)

@Serializable
data class JoinChallengeBody(
    @SerialName("invite_code") val inviteCode: String,
    @SerialName("display_name") val displayName: String
)

@Serializable
data class JoinRequestDecisionBody(val approve: Boolean)

@Serializable
data class SubmitProgressBody(
    val day: String,
    @SerialName("progress_percent") val progressPercent: Double
)

@Serializable
data class TransferCreatorBody(@SerialName("new_creator_participant_id") val newCreatorParticipantId: String)

@Serializable
data class SocialParticipantDto(
    @SerialName("participant_id") val participantId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("progress_percent") val progressPercent: Double,
    val rank: Int = 0,
    @SerialName("is_creator") val isCreator: Boolean = false,
    @SerialName("last_progress_day") val lastProgressDay: String? = null
)

@Serializable
data class SocialJoinRequestDto(
    @SerialName("request_id") val requestId: String,
    @SerialName("participant_id") val participantId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("requested_at") val requestedAt: String = ""
)

@Serializable
data class ViewerDto(
    @SerialName("participant_id") val participantId: String,
    val role: String,
    @SerialName("last_progress_day") val lastProgressDay: String? = null
)

@Serializable
data class SocialChallengeDetailDto(
    val id: String,
    val title: String,
    val description: String = "",
    val status: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    @SerialName("results_available_until") val resultsAvailableUntil: String? = null,
    val viewer: ViewerDto? = null,
    val participants: List<SocialParticipantDto> = emptyList(),
    @SerialName("pending_join_requests") val pendingJoinRequests: List<SocialJoinRequestDto> = emptyList()
)

@Serializable
data class SocialChallengePreviewDto(
    val id: String,
    val title: String,
    val description: String = "",
    val status: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    @SerialName("participant_count") val participantCount: Int = 0
)

@Serializable
data class CredentialResponseDto(
    @SerialName("challenge_id") val challengeId: String,
    @SerialName("invite_code") val inviteCode: String? = null,
    @SerialName("participant_id") val participantId: String,
    @SerialName("participant_token") val participantToken: String,
    @SerialName("request_id") val requestId: String? = null,
    val challenge: SocialChallengeDetailDto
)

interface SocialChallengeApi {
    @POST("api/v1/challenges")
    suspend fun createChallenge(@Body body: CreateSocialChallengeRequest): CredentialResponseDto

    @POST("api/v1/challenges/preview")
    suspend fun preview(@Body body: InviteCodeBody): SocialChallengePreviewDto

    @POST("api/v1/challenges/join")
    suspend fun join(@Body body: JoinChallengeBody): CredentialResponseDto

    @GET("api/v1/challenges/{challengeId}")
    suspend fun getChallengeDetail(
        @Path("challengeId") challengeId: String,
        @Header(PARTICIPANT_TOKEN_HEADER) token: String
    ): SocialChallengeDetailDto

    @POST("api/v1/challenges/{challengeId}/join-requests/{requestId}/decision")
    suspend fun decideJoinRequest(
        @Path("challengeId") challengeId: String,
        @Path("requestId") requestId: String,
        @Header(PARTICIPANT_TOKEN_HEADER) token: String,
        @Body body: JoinRequestDecisionBody
    ): SocialChallengeDetailDto

    @DELETE("api/v1/challenges/{challengeId}/participants/{participantId}")
    suspend fun removeParticipant(
        @Path("challengeId") challengeId: String,
        @Path("participantId") participantId: String,
        @Header(PARTICIPANT_TOKEN_HEADER) token: String
    ): Response<Unit>

    @POST("api/v1/challenges/{challengeId}/progress")
    suspend fun submitProgress(
        @Path("challengeId") challengeId: String,
        @Header(PARTICIPANT_TOKEN_HEADER) token: String,
        @Body body: SubmitProgressBody
    ): SocialChallengeDetailDto

    @POST("api/v1/challenges/{challengeId}/transfer-creator")
    suspend fun transferCreator(
        @Path("challengeId") challengeId: String,
        @Header(PARTICIPANT_TOKEN_HEADER) token: String,
        @Body body: TransferCreatorBody
    ): SocialChallengeDetailDto

    @POST("api/v1/challenges/{challengeId}/terminate")
    suspend fun terminateEarly(
        @Path("challengeId") challengeId: String,
        @Header(PARTICIPANT_TOKEN_HEADER) token: String
    ): SocialChallengeDetailDto
}
