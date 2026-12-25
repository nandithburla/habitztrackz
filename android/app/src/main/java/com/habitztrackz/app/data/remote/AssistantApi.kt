package com.habitztrackz.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

/*
 * AI assistant API (backend/app/routers/assistant.py and coach.py).
 * Habit assistant - sent: the conversation, the device's local time, and the user's habit names and ids, so the assistant can
 * refer to existing habits. Never sent: history, notes or photos.
 * Nutrition and Workout assistants - sent: the conversation, the local time, that app's own targets and recent
 * entries, the plan's notes, and a meal photo when the user attaches one. The server stores nothing.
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

@Serializable
data class CoachContextDto(val now: String, val data: JsonObject, val notes: String = "")

@Serializable
data class NutritionChatRequest(
    val messages: List<AssistantMessageDto>,
    val context: CoachContextDto,
    @SerialName("image_jpeg_base64") val imageJpegBase64: String? = null
)

@Serializable
data class WorkoutChatRequest(val messages: List<AssistantMessageDto>, val context: CoachContextDto)

@Serializable
data class FoodItemDto(
    val name: String,
    val amount: String = "",
    val calories: Double = 0.0,
    @SerialName("protein_g") val proteinG: Double = 0.0,
    @SerialName("carbs_g") val carbsG: Double = 0.0,
    @SerialName("fat_g") val fatG: Double = 0.0,
    val estimated: Boolean = true
)

@Serializable
data class MealEntryDto(val date: String, val meal: String, val items: List<FoodItemDto>)

@Serializable
data class ShakeEntryDto(val date: String, val portion: Double = 1.0, val creatine: Boolean = true)

@Serializable
data class WeightEntryDto(val date: String, val kg: Double)

@Serializable
data class NutritionDraftDto(
    val meals: List<MealEntryDto> = emptyList(),
    val shake: ShakeEntryDto? = null,
    val weight: WeightEntryDto? = null,
    @SerialName("saved_foods") val savedFoods: List<FoodItemDto> = emptyList(),
    @SerialName("photo_check") val photoCheck: String = "",
    @SerialName("replaces_last") val replacesLast: Boolean = false
)

@Serializable
data class NutritionChatResponse(val reply: String, val draft: NutritionDraftDto? = null)

@Serializable
data class WorkoutSetDto(val set: Int, val weight: String = "", val reps: Int, val side: String = "", val drop: Boolean = false)

@Serializable
data class WorkoutExerciseDto(val name: String, val extra: Boolean = false, val sets: List<WorkoutSetDto>)

@Serializable
data class WorkoutDraftDto(
    val date: String,
    val day: String,
    val note: String = "",
    val exercises: List<WorkoutExerciseDto>,
    @SerialName("replaces_last") val replacesLast: Boolean = false
)

@Serializable
data class WorkoutChatResponse(val reply: String, val draft: WorkoutDraftDto? = null)

interface AssistantApi {
    @GET("api/v1/assistant/status")
    suspend fun status(): Response<AssistantStatusDto>

    @POST("api/v1/assistant/chat")
    suspend fun chat(@Body body: AssistantChatRequest): Response<AssistantChatResponse>

    @POST("api/v1/assistant/nutrition")
    suspend fun nutrition(@Body body: NutritionChatRequest): Response<NutritionChatResponse>

    @POST("api/v1/assistant/workout")
    suspend fun workout(@Body body: WorkoutChatRequest): Response<WorkoutChatResponse>
}
