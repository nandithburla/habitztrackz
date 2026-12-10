package com.habitztrackz.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

/*
 * AI assistant API (backend/app/routers/assistant.py).
 * Sent: the conversation, the device's local time, and the user's habit names and ids, so the assistant can
 * refer to existing habits. Never sent: history, notes, journal entries or photos. The server stores nothing.
 */

@Serializable
data class AssistantMessageDto(val role: String, val content: String)

@Serializable
data class AssistantHabitRefDto(val id: Long, val name: String)

@Serializable
data class AssistantContextDto(val now: String, val habits: List<AssistantHabitRefDto>)

@Serializable
data class AssistantChatRequest(val messages: List<AssistantMessageDto>, val context: AssistantContextDto)

@Serializable
data class AssistantReminderDto(val hour: Int, val minute: Int, val alarm: Boolean = false)

@Serializable
data class AssistantActionDto(
    val type: String,
    val name: String? = null,
    val reminders: List<AssistantReminderDto> = emptyList(),
    @SerialName("habit_type") val habitType: String = "YES_NO",
    val target: Double? = null,
    val unit: String? = null,
    val schedule: String = "DAILY",
    val weekdays: List<Int> = emptyList(),
    val description: String = "",
    @SerialName("habit_id") val habitId: Long? = null
)

@Serializable
data class AssistantChatResponse(val reply: String, val action: AssistantActionDto? = null)

@Serializable
data class AssistantStatusDto(val available: Boolean = false)

@Serializable
data class ApiErrorDto(val detail: String = "")

interface AssistantApi {
    @GET("api/v1/assistant/status")
    suspend fun status(): Response<AssistantStatusDto>

    @POST("api/v1/assistant/chat")
    suspend fun chat(@Body body: AssistantChatRequest): Response<AssistantChatResponse>
}
