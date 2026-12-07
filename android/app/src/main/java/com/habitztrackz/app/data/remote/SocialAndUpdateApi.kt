package com.habitztrackz.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Url

@Serializable
data class CreateSocialChallengeRequest(
    val title: String,
    val description: String = "",
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    @SerialName("creator_participant_id") val creatorParticipantId: String,
    @SerialName("creator_display_name") val creatorDisplayName: String
)

@Serializable
data class CreateSocialChallengeResponse(
    val id: String,
    @SerialName("invite_code") val inviteCode: String,
    @SerialName("creator_token") val creatorToken: String,
    val title: String,
    val description: String,
    val status: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String
)

@Serializable
data class SocialParticipantDto(
    @SerialName("participant_id") val participantId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("progress_percent") val progressPercent: Double,
    @SerialName("is_creator") val isCreator: Boolean = false,
    @SerialName("updated_at") val updatedAt: String = ""
)

@Serializable
data class SocialJoinRequestDto(
    @SerialName("request_id") val requestId: String,
    @SerialName("participant_id") val participantId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("requested_at") val requestedAt: String = ""
)

@Serializable
data class SocialChallengeDetailDto(
    val id: String,
    @SerialName("invite_code") val inviteCode: String,
    val title: String,
    val description: String,
    val status: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    val participants: List<SocialParticipantDto> = emptyList(),
    @SerialName("pending_join_requests") val pendingJoinRequests: List<SocialJoinRequestDto> = emptyList()
)

@Serializable
data class SubmitJoinRequestBody(
    @SerialName("participant_id") val participantId: String,
    @SerialName("display_name") val displayName: String
)

@Serializable
data class JoinRequestDecisionBody(
    val approve: Boolean
)

@Serializable
data class UpdateProgressBody(
    @SerialName("participant_id") val participantId: String,
    @SerialName("progress_percent") val progressPercent: Double
)

@Serializable
data class AppUpdateReleaseDto(
    @SerialName("version_code") val versionCode: Int,
    @SerialName("version_name") val versionName: String,
    @SerialName("release_notes") val releaseNotes: String,
    @SerialName("apk_url") val apkUrl: String,
    @SerialName("apk_size_bytes") val apkSizeBytes: Long = 0L,
    val sha256: String,
    @SerialName("signing_cert_sha256") val signingCertSha256: String = "",
    @SerialName("min_sdk") val minSdk: Int = 28,
    @SerialName("published_at") val publishedAt: String = ""
)

interface SocialChallengeApi {
    @POST("api/v1/challenges")
    suspend fun createChallenge(@Body body: CreateSocialChallengeRequest): CreateSocialChallengeResponse

    @GET("api/v1/challenges/by-code/{inviteCode}")
    suspend fun previewByInviteCode(@Path("inviteCode") inviteCode: String): SocialChallengeDetailDto

    @POST("api/v1/challenges/{challengeId}/join-requests")
    suspend fun submitJoinRequest(
        @Path("challengeId") challengeId: String,
        @Body body: SubmitJoinRequestBody
    ): SocialJoinRequestDto

    @POST("api/v1/challenges/{challengeId}/join-requests/{requestId}/decision")
    suspend fun decideJoinRequest(
        @Path("challengeId") challengeId: String,
        @Path("requestId") requestId: String,
        @Header("X-Creator-Token") creatorToken: String,
        @Body body: JoinRequestDecisionBody
    ): SocialChallengeDetailDto

    @DELETE("api/v1/challenges/{challengeId}/participants/{participantId}")
    suspend fun removeParticipant(
        @Path("challengeId") challengeId: String,
        @Path("participantId") participantId: String,
        @Header("X-Creator-Token") creatorToken: String? = null,
        @Header("X-Participant-Id") requesterParticipantId: String? = null
    )

    @PUT("api/v1/challenges/{challengeId}/progress")
    suspend fun updateProgress(
        @Path("challengeId") challengeId: String,
        @Body body: UpdateProgressBody
    ): SocialChallengeDetailDto

    @GET("api/v1/challenges/{challengeId}")
    suspend fun getChallengeDetail(
        @Path("challengeId") challengeId: String,
        @Header("X-Creator-Token") creatorToken: String? = null
    ): SocialChallengeDetailDto

    @POST("api/v1/challenges/{challengeId}/terminate")
    suspend fun terminateEarly(
        @Path("challengeId") challengeId: String,
        @Header("X-Creator-Token") creatorToken: String
    ): SocialChallengeDetailDto
}

interface AppUpdateApi {
    @GET
    suspend fun fetchLatestRelease(@Url url: String): AppUpdateReleaseDto
}
