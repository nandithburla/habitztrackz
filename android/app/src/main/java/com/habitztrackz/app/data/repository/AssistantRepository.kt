package com.habitztrackz.app.data.repository

import com.habitztrackz.app.BuildConfig
import com.habitztrackz.app.data.remote.ApiErrorDto
import com.habitztrackz.app.data.remote.AssistantActionDto
import com.habitztrackz.app.data.remote.AssistantApi
import com.habitztrackz.app.data.remote.AssistantChatRequest
import com.habitztrackz.app.data.remote.AssistantContextDto
import com.habitztrackz.app.data.remote.AssistantHabitRefDto
import com.habitztrackz.app.data.remote.AssistantMessageDto
import com.habitztrackz.app.data.remote.CoachContextDto
import com.habitztrackz.app.data.remote.NutritionChatRequest
import com.habitztrackz.app.data.remote.NutritionChatResponse
import com.habitztrackz.app.data.remote.WorkoutChatRequest
import com.habitztrackz.app.data.remote.WorkoutChatResponse
import com.habitztrackz.app.domain.model.Habit
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

sealed class AssistantResult {
    data class Reply(val text: String, val action: AssistantActionDto?) : AssistantResult()
    data class Error(val message: String) : AssistantResult()
}

sealed class CallResult<out T> {
    data class Ok<T>(val body: T) : CallResult<T>()
    data class Failed(val message: String) : CallResult<Nothing>()
}

@Singleton
class AssistantRepository @Inject constructor(
    private val api: AssistantApi,
    private val json: Json
) {
    val isConfigured: Boolean get() = BuildConfig.SOCIAL_API_BASE_URL.isNotBlank()

    /** true/false when the server answered; null when it could not be reached. */
    suspend fun isAvailable(): Boolean? {
        if (!isConfigured) return false
        return try {
            val response = api.status()
            if (response.isSuccessful) response.body()?.available == true else null
        } catch (e: IOException) {
            null
        }
    }

    suspend fun send(conversation: List<AssistantMessageDto>, habits: List<Habit>): AssistantResult {
        if (!isConfigured) return AssistantResult.Error("The assistant isn't available in this version of the app.")
        val request = AssistantChatRequest(
            messages = conversation.takeLast(MAX_MESSAGES).map { it.copy(content = it.content.take(MAX_CHARS)) },
            context = AssistantContextDto(
                now = LocalDateTime.now().withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                habits = habits.take(MAX_HABITS).map { AssistantHabitRefDto(it.id, it.name.take(80)) }
            )
        )
        return when (val result = call { api.chat(request) }) {
            is CallResult.Failed -> AssistantResult.Error(result.message)
            is CallResult.Ok -> AssistantResult.Reply(result.body.reply, result.body.action)
        }
    }

    suspend fun nutrition(
        conversation: List<AssistantMessageDto>, data: JsonObject, notes: String, photoJpeg: ByteArray?
    ): CallResult<NutritionChatResponse> = call {
        api.nutrition(
            NutritionChatRequest(coachMessages(conversation), coachContext(data, notes), photoJpeg?.let { Base64.getEncoder().encodeToString(it) })
        )
    }

    suspend fun workout(conversation: List<AssistantMessageDto>, data: JsonObject, notes: String): CallResult<WorkoutChatResponse> =
        call { api.workout(WorkoutChatRequest(coachMessages(conversation), coachContext(data, notes))) }

    private fun coachMessages(conversation: List<AssistantMessageDto>) =
        conversation.takeLast(MAX_COACH_MESSAGES).map { it.copy(content = it.content.take(MAX_COACH_CHARS)) }

    private fun coachContext(data: JsonObject, notes: String) = CoachContextDto(
        now = LocalDateTime.now().withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
        data = data,
        notes = notes.take(MAX_NOTES)
    )

    private suspend fun <T : Any> call(request: suspend () -> Response<T>): CallResult<T> {
        if (!isConfigured) return CallResult.Failed("The assistant isn't available in this version of the app.")
        return try {
            val response = request()
            val body = response.body()
            if (response.isSuccessful && body != null) CallResult.Ok(body)
            else CallResult.Failed(errorMessage(response.code(), response.errorBody()?.string()))
        } catch (e: UnknownHostException) {
            CallResult.Failed("No internet connection. Check your connection and try again.")
        } catch (e: InterruptedIOException) {
            CallResult.Failed("The assistant took too long to answer. Please try again.")
        } catch (e: IOException) {
            CallResult.Failed("Couldn't reach the assistant. Check your connection and try again.")
        } catch (e: SerializationException) {
            CallResult.Failed("The assistant's answer couldn't be read. Please try again.")
        }
    }

    private fun errorMessage(code: Int, body: String?): String {
        val detail = body?.let { runCatching { json.decodeFromString<ApiErrorDto>(it).detail }.getOrNull() }.orEmpty()
        return when (code) {
            429, 502 -> detail.ifBlank { "The assistant is busy right now. Please try again in a minute." }
            503 -> "The assistant isn't set up yet."
            422 -> "That message is too long. Please keep it shorter."
            else -> "Something went wrong. Please try again."
        }
    }

    companion object {
        private const val MAX_MESSAGES = 20
        private const val MAX_CHARS = 1000
        private const val MAX_COACH_MESSAGES = 10
        const val MAX_COACH_CHARS = 6000
        private const val MAX_NOTES = 8000
        private const val MAX_HABITS = 100
    }
}
