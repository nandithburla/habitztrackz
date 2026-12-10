package com.habitztrackz.app.data.repository

import com.habitztrackz.app.BuildConfig
import com.habitztrackz.app.data.remote.ApiErrorDto
import com.habitztrackz.app.data.remote.AssistantActionDto
import com.habitztrackz.app.data.remote.AssistantApi
import com.habitztrackz.app.data.remote.AssistantChatRequest
import com.habitztrackz.app.data.remote.AssistantContextDto
import com.habitztrackz.app.data.remote.AssistantHabitRefDto
import com.habitztrackz.app.data.remote.AssistantMessageDto
import com.habitztrackz.app.domain.model.Habit
import kotlinx.serialization.json.Json
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

sealed class AssistantResult {
    data class Reply(val text: String, val action: AssistantActionDto?) : AssistantResult()
    data class Error(val message: String) : AssistantResult()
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
        return try {
            val response = api.chat(request)
            val body = response.body()
            if (response.isSuccessful && body != null) {
                AssistantResult.Reply(body.reply, body.action)
            } else {
                AssistantResult.Error(errorMessage(response.code(), response.errorBody()?.string()))
            }
        } catch (e: UnknownHostException) {
            AssistantResult.Error("No internet connection. Check your connection and try again.")
        } catch (e: InterruptedIOException) {
            AssistantResult.Error("The assistant is starting up. Please try again in a moment.")
        } catch (e: IOException) {
            AssistantResult.Error("Couldn't reach the assistant. Check your connection and try again.")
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

    private companion object {
        const val MAX_MESSAGES = 20
        const val MAX_CHARS = 1000
        const val MAX_HABITS = 100
    }
}
