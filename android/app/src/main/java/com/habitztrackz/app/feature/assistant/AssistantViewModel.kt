package com.habitztrackz.app.feature.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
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
    val available: Boolean? = null,
    /** Voices to choose from, best first. Empty until speech is ready. */
    val voices: List<VoiceOption> = emptyList(),
    /** Saved voice name; empty means automatic (the best voice). */
    val selectedVoice: String = ""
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
    private val voiceOptions = MutableStateFlow<List<VoiceOption>>(emptyList())
    private val habits: StateFlow<List<Habit>> =
        habitRepository.observeActiveHabits().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val uiState: StateFlow<AssistantUiState> = combine(
        items, sending, available, preferencesRepository.preferencesFlow, voiceOptions
    ) { list, isSending, isAvailable, prefs, voices ->
        savedVoice = prefs.assistantVoiceName
        AssistantUiState(
            items = list,
            sending = isSending,
            consentGiven = prefs.assistantConsentGiven,
            speakReplies = prefs.assistantSpeakReplies,
            use24Hour = prefs.use24HourFormat,
            available = isAvailable,
            voices = voices,
            selectedVoice = prefs.assistantVoiceName
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AssistantUiState())

    /** Emitted when the assistant asked a question in a voice conversation: the screen opens the mic again. */
    private val listenRequests = Channel<Unit>(Channel.CONFLATED)
    val listenAgain = listenRequests.receiveAsFlow()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var voiceConversation = false
    private var listenAfterSpeaking = false
    @Volatile private var savedVoice = ""
    private var onTtsReady: (() -> Unit)? = null
    private var quickState: QuickState = QuickState.None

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

    /** Called when the voice picker opens: starts speech so the list of voices can load. */
    fun loadVoices() = ensureTts()

    /** Saves the voice (empty = automatic) and plays a short sample with it. */
    fun chooseVoice(name: String) {
        savedVoice = name
        viewModelScope.launch { preferencesRepository.updateAssistantVoice(name) }
        tts?.let { applyVoice(it) }
        listenAfterSpeaking = false
        if (ttsReady) tts?.speak(VoicePicker.SAMPLE, TextToSpeech.QUEUE_FLUSH, null, "sample")
        else onTtsReady = { tts?.speak(VoicePicker.SAMPLE, TextToSpeech.QUEUE_FLUSH, null, "sample") }
        ensureTts()
    }

    fun newConversation() {
        tts?.stop()
        voiceConversation = false
        quickState = QuickState.None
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

        // Common commands are understood on the phone: instant, and they work offline.
        val quick = QuickCommands.handle(message, habits.value, quickState, uiState.value.use24Hour)
        if (quick != null) {
            quickState = quick.next
            viewModelScope.launch {
                val outcome = quick.action?.let { action ->
                    runCatching { executor.execute(action, habits.value) }
                        .getOrElse { ActionOutcome.Failed("Something went wrong while saving. Please try again.") }
                }
                val reply = replyFor(outcome, quick.reply)
                addReply(reply, outcome, isError = false)
                sending.value = false
            }
            return
        }
        quickState = QuickState.None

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
                    val reply = replyFor(outcome, result.text)
                    addReply(reply, outcome, isError = false)
                }
            }
            sending.value = false
        }
    }

    private fun replyFor(outcome: ActionOutcome?, text: String): String = when {
        outcome is ActionOutcome.Failed -> outcome.message
        outcome is ActionOutcome.Completed && outcome.resumed -> "${outcome.name} was paused, so I resumed it and marked it done."
        else -> text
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
                tts?.let { applyVoice(it) }
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) = afterSpeaking()

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = afterSpeaking()
                })
                onTtsReady?.invoke()
                onTtsReady = null
            }
        }
    }

    /** Uses the saved voice, or the best-sounding installed one, at a natural pace. */
    private fun applyVoice(engine: TextToSpeech) {
        val locale = Locale.getDefault()
        val available: List<Voice> = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        val infos = available.map {
            VoiceInfo(
                name = it.name,
                language = it.locale.language,
                country = it.locale.country,
                quality = it.quality,
                requiresNetwork = it.isNetworkConnectionRequired,
                notInstalled = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features.orEmpty()
            )
        }
        voiceOptions.value = VoicePicker.options(infos, locale)
        val best = VoicePicker.choose(infos, savedVoice, locale)
        val voice = best?.let { b -> available.firstOrNull { it.name == b.name } }
        if (voice == null || runCatching { engine.setVoice(voice) }.getOrDefault(TextToSpeech.ERROR) != TextToSpeech.SUCCESS) {
            engine.language = locale
        }
        engine.setSpeechRate(0.95f)
        engine.setPitch(1.0f)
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
        val spoken = VoicePicker.cleanForSpeech(text)
        if (spoken.isEmpty()) { afterSpeaking(); return }
        engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "reply-${ids.get()}")
    }

    override fun onCleared() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
