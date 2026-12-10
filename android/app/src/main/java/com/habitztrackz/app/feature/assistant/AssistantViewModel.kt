package com.habitztrackz.app.feature.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.remote.AssistantMessageDto
import com.habitztrackz.app.data.repository.AssistantRepository
import com.habitztrackz.app.data.repository.AssistantResult
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.model.Habit
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

data class ChatItem(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val outcome: ActionOutcome? = null,
    /** Errors are shown but not sent back to the model as conversation. */
    val isError: Boolean = false
)

data class AssistantUiState(
    val items: List<ChatItem> = emptyList(),
    val sending: Boolean = false,
    val consentGiven: Boolean? = null,
    val speakReplies: Boolean = true,
    val use24Hour: Boolean = false,
    /** null while checking or when the server could not be reached. */
    val available: Boolean? = null
)

@HiltViewModel
class AssistantViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val assistantRepository: AssistantRepository,
    private val executor: AssistantActionExecutor,
    habitRepository: HabitRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val ids = AtomicLong()
    private val items = MutableStateFlow<List<ChatItem>>(emptyList())
    private val sending = MutableStateFlow(false)
    private val available = MutableStateFlow<Boolean?>(null)
    private val habits: StateFlow<List<Habit>> =
        habitRepository.observeActiveHabits().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val uiState: StateFlow<AssistantUiState> = combine(
        items, sending, available, preferencesRepository.preferencesFlow
    ) { list, isSending, isAvailable, prefs ->
        AssistantUiState(
            items = list,
            sending = isSending,
            consentGiven = prefs.assistantConsentGiven,
            speakReplies = prefs.assistantSpeakReplies,
            use24Hour = prefs.use24HourFormat,
            available = isAvailable
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AssistantUiState())

    /** Emitted when the assistant asked a question in a voice conversation: the screen opens the mic again. */
    private val listenRequests = Channel<Unit>(Channel.CONFLATED)
    val listenAgain = listenRequests.receiveAsFlow()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var voiceConversation = false
    private var listenAfterSpeaking = false

    init {
        viewModelScope.launch { available.value = assistantRepository.isAvailable() }
    }

    fun giveConsent() {
        viewModelScope.launch { preferencesRepository.updateAssistantConsent(true) }
    }

    fun setSpeakReplies(enabled: Boolean) {
        if (!enabled) tts?.stop()
        viewModelScope.launch { preferencesRepository.updateAssistantSpeakReplies(enabled) }
    }

    fun newConversation() {
        tts?.stop()
        voiceConversation = false
        items.value = emptyList()
    }

    /** Stop talking when the user starts typing or taps the mic. */
    fun interrupt() {
        tts?.stop()
        listenAfterSpeaking = false
    }

    fun voiceInputCancelled() {
        voiceConversation = false
    }

    fun send(text: String, fromVoice: Boolean = false) {
        val message = text.trim()
        if (message.isEmpty() || sending.value) return
        interrupt()
        voiceConversation = fromVoice
        if (fromVoice) ensureTts()
        items.value = items.value + ChatItem(ids.incrementAndGet(), fromUser = true, text = message)
        sending.value = true
        viewModelScope.launch {
            val conversation = items.value.filterNot { it.isError }.map {
                AssistantMessageDto(role = if (it.fromUser) "user" else "assistant", content = it.text)
            }
            when (val result = assistantRepository.send(conversation, habits.value)) {
                is AssistantResult.Error -> {
                    available.value = available.value ?: true
                    addReply(result.message, outcome = null, isError = true)
                }
                is AssistantResult.Reply -> {
                    available.value = true
                    val outcome = result.action?.let { action ->
                        runCatching { executor.execute(action, habits.value) }
                            .getOrElse { ActionOutcome.Failed("Something went wrong while saving. Please try again.") }
                    }
                    val reply = if (outcome is ActionOutcome.Failed) outcome.message else result.text
                    addReply(reply, outcome, isError = false)
                }
            }
            sending.value = false
        }
    }

    private fun addReply(text: String, outcome: ActionOutcome?, isError: Boolean) {
        items.value = items.value + ChatItem(ids.incrementAndGet(), fromUser = false, text = text, outcome = outcome, isError = isError)
        // Keep a voice conversation going while the assistant is still asking questions.
        val askingQuestion = !isError && (outcome == null || outcome is ActionOutcome.Failed)
        val keepListening = voiceConversation && askingQuestion
        if (voiceConversation && uiState.value.speakReplies) {
            listenAfterSpeaking = keepListening
            speak(text)
        } else if (keepListening) {
            listenRequests.trySend(Unit)
        }
        if (!keepListening) voiceConversation = false
    }

    private fun ensureTts() {
        if (tts != null) return
        tts = TextToSpeech(appContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) = afterSpeaking()

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = afterSpeaking()
                })
            }
        }
    }

    private fun afterSpeaking() {
        if (listenAfterSpeaking) {
            listenAfterSpeaking = false
            viewModelScope.launch(Dispatchers.Main) { listenRequests.send(Unit) }
        }
    }

    private fun speak(text: String) {
        val engine = tts
        if (engine == null || !ttsReady) {
            // Speech is not ready (or not installed): continue the conversation without it.
            afterSpeaking()
            return
        }
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply-${ids.get()}")
    }

    override fun onCleared() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
