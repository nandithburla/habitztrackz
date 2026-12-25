package com.habitztrackz.app.feature.coach

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.core.apps.AppSpace
import com.habitztrackz.app.core.apps.ToolSettings
import com.habitztrackz.app.data.coach.CoachRepository
import com.habitztrackz.app.data.coach.SavedNutrition
import com.habitztrackz.app.data.coach.SavedWorkout
import com.habitztrackz.app.data.remote.AssistantMessageDto
import com.habitztrackz.app.data.remote.NutritionDraftDto
import com.habitztrackz.app.data.remote.WorkoutDraftDto
import com.habitztrackz.app.data.repository.AssistantRepository
import com.habitztrackz.app.data.repository.CallResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

enum class DraftState { OPEN, SAVING, SAVED, CLOSED }

class CoachPhoto(val jpeg: ByteArray)

data class CoachItem(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val photo: CoachPhoto? = null,
    val nutrition: NutritionDraftDto? = null,
    val workout: WorkoutDraftDto? = null,
    val state: DraftState = DraftState.CLOSED,
    /** Shown on the draft before saving, e.g. "Lunch already has 650 kcal". */
    val hints: List<String> = emptyList(),
    /** A workout with the same name is already logged on that day. */
    val existingSessionId: Long? = null,
    /** The saved entry this draft corrects. */
    val replacesItemId: Long? = null,
    /** A meal saved earlier in this chat; the user chooses between adding to it and replacing it. */
    val mayReplaceItemId: Long? = null,
    /** Totals, records and tips after saving. */
    val result: List<String> = emptyList(),
    val isError: Boolean = false
) {
    val hasDraft get() = nutrition != null || workout != null
}

data class CoachUiState(val items: List<CoachItem> = emptyList(), val sending: Boolean = false, val consent: Boolean = false)

/** The chat of the Nutrition and Workout assistants. Drafts are saved only when the user taps Save. */
@HiltViewModel
class CoachAssistantViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val assistant: AssistantRepository,
    private val coach: CoachRepository,
    private val settings: ToolSettings
) : ViewModel() {
    val app: AppSpace = AppSpace.fromId(savedStateHandle.get<String>("app")) ?: AppSpace.SURPLUS

    private val compact = Json { encodeDefaults = true }
    private val ids = AtomicLong()
    private val items = MutableStateFlow<List<CoachItem>>(emptyList())
    private val sending = MutableStateFlow(false)
    private val consent = MutableStateFlow(settings.aiConsent(app))
    private val savedNutrition = mutableMapOf<Long, SavedNutrition>()
    private val savedWorkouts = mutableMapOf<Long, SavedWorkout>()

    val uiState: StateFlow<CoachUiState> = combine(items, sending, consent, ::CoachUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CoachUiState(consent = settings.aiConsent(app)))

    fun giveConsent() {
        settings.setAiConsent(app)
        consent.value = true
    }

    fun newConversation() {
        if (!sending.value) items.value = emptyList()
    }

    fun send(text: String, photo: CoachPhoto? = null) {
        val message = text.trim().ifEmpty { if (photo != null) "Here is my meal photo." else "" }
        if (message.isEmpty() || sending.value) return
        items.update { it + CoachItem(ids.incrementAndGet(), fromUser = true, text = message, photo = photo) }
        sending.value = true
        viewModelScope.launch {
            try {
                val conversation = conversation()
                val notes = coach.getPlan()
                if (app == AppSpace.WORKOUT) {
                    when (val r = assistant.workout(conversation, coach.workoutContext(), notes?.workout?.notes.orEmpty())) {
                        is CallResult.Failed -> addError(r.message)
                        is CallResult.Ok -> addWorkout(r.body.reply, r.body.draft)
                    }
                } else {
                    when (val r = assistant.nutrition(conversation, coach.nutritionContext(), notes?.nutrition?.notes.orEmpty(), photo?.jpeg)) {
                        is CallResult.Failed -> addError(r.message)
                        is CallResult.Ok -> addNutrition(r.body.reply, r.body.draft)
                    }
                }
            } finally {
                sending.value = false
            }
        }
    }

    private fun addError(message: String) = items.update { it + CoachItem(ids.incrementAndGet(), fromUser = false, text = message, isError = true) }

    private suspend fun addNutrition(reply: String, answer: NutritionDraftDto?) {
        if (answer == null) return add(CoachItem(ids.incrementAndGet(), fromUser = false, text = reply))
        val keys = Corrections.mealKeys(answer)
        fun overlaps(i: CoachItem) = i.nutrition?.let { d -> Corrections.mealKeys(d).any { it in keys } } == true
        val base = Corrections.base(items.value, answer.replacesLast, ::overlaps)
        val old = base?.nutrition
        val draft = if (old != null) Corrections.merge(old, answer) else answer
        val replaces = Corrections.savedIdBehind(base)
        // The assistant doesn't always say when it corrects something, so the user is asked.
        val maybe = if (replaces == null) Corrections.alreadySaved(items.value, ::overlaps)?.id else null
        val hints = when {
            replaces != null -> removedHint(old?.let { Corrections.removed(it, draft) })
            maybe != null -> emptyList()
            else -> coach.alreadyLogged(draft)
        }
        add(
            CoachItem(
                ids.incrementAndGet(), fromUser = false, text = reply, nutrition = draft, hints = hints,
                replacesItemId = replaces, mayReplaceItemId = maybe, state = DraftState.OPEN
            ),
            closes = base
        )
    }

    private suspend fun addWorkout(reply: String, answer: WorkoutDraftDto?) {
        if (answer == null) return add(CoachItem(ids.incrementAndGet(), fromUser = false, text = reply))
        fun overlaps(i: CoachItem) = i.workout?.date == answer.date && i.workout.day == answer.day
        // The same workout on the same day is one workout, also when the assistant doesn't say so.
        val base = Corrections.base(items.value, answer.replacesLast, ::overlaps) ?: Corrections.alreadySaved(items.value, ::overlaps)
        val old = base?.workout
        val draft = if (old != null) Corrections.merge(old, answer) else answer
        val replaces = Corrections.savedIdBehind(base)
        add(
            CoachItem(
                ids.incrementAndGet(), fromUser = false, text = reply, workout = draft, replacesItemId = replaces, state = DraftState.OPEN,
                hints = if (replaces == null) emptyList() else removedHint(old?.let { Corrections.removed(it, draft) }),
                existingSessionId = if (replaces == null) coach.sameWorkout(draft)?.id else null
            ),
            closes = base
        )
    }

    private fun removedHint(names: List<String>?): List<String> =
        if (names.isNullOrEmpty()) emptyList() else listOf("Saving removes: ${names.joinToString(", ")}.")

    /** Adds [item]; the waiting draft it corrects is closed, so the same thing can't be saved twice. */
    private fun add(item: CoachItem, closes: CoachItem? = null) = items.update { list ->
        list.map { if (it.id == closes?.id && it.state == DraftState.OPEN) it.copy(state = DraftState.CLOSED) else it } + item
    }

    /** Saves the draft of [itemId]. [replaceExisting]: instead of the same workout or meal that is already saved. */
    fun save(itemId: Long, replaceExisting: Boolean = false) {
        val item = items.value.firstOrNull { it.id == itemId && it.state == DraftState.OPEN } ?: return
        change(itemId) { it.copy(state = DraftState.SAVING) }
        viewModelScope.launch {
            val lines = runCatching {
                if (item.workout != null) {
                    val old = item.replacesItemId?.let { savedWorkouts[it]?.sessionId } ?: item.existingSessionId.takeIf { replaceExisting }
                    coach.saveWorkout(item.workout, old).also { savedWorkouts[itemId] = it }.lines
                } else {
                    val oldId = item.replacesItemId ?: item.mayReplaceItemId.takeIf { replaceExisting }
                    val old = items.value.firstOrNull { it.id == item.mayReplaceItemId }?.nutrition.takeIf { replaceExisting }
                    val draft = if (old != null) Corrections.merge(old, item.nutrition!!) else item.nutrition!!
                    change(itemId) { it.copy(nutrition = draft) }
                    coach.saveNutrition(draft, oldId?.let { savedNutrition[it] }).also { savedNutrition[itemId] = it }.lines
                }
            }.getOrNull()
            if (lines == null) {
                change(itemId) { it.copy(state = DraftState.OPEN) }
                addError("Something went wrong while saving. Please try again.")
            } else {
                change(itemId) { it.copy(state = DraftState.SAVED, result = lines) }
                // What it corrected no longer exists.
                (item.replacesItemId ?: item.mayReplaceItemId.takeIf { replaceExisting })?.let { old -> change(old) { it.copy(state = DraftState.CLOSED) } }
            }
        }
    }

    fun discard(itemId: Long) = change(itemId) { if (it.state == DraftState.OPEN) it.copy(state = DraftState.CLOSED) else it }

    private fun change(id: Long, edit: (CoachItem) -> CoachItem) = items.update { list -> list.map { if (it.id == id) edit(it) else it } }

    private fun conversation(): List<AssistantMessageDto> = items.value.filterNot { it.isError }.map { item ->
        val draft = item.nutrition?.let { compact.encodeToString(it) } ?: item.workout?.let { compact.encodeToString(it) }
        AssistantMessageDto(
            role = if (item.fromUser) "user" else "assistant",
            content = when {
                draft == null -> item.text
                item.state == DraftState.SAVED -> "${item.text}\n[saved] draft: $draft"
                else -> "${item.text}\n[not saved] draft: $draft"
            }
        )
    }
}
