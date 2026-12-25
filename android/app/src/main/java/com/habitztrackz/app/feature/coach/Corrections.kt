package com.habitztrackz.app.feature.coach

import com.habitztrackz.app.data.coach.MealType
import com.habitztrackz.app.data.remote.NutritionDraftDto
import com.habitztrackz.app.data.remote.WorkoutDraftDto
import com.habitztrackz.app.feature.workout.WorkoutMath

/**
 * "No, it was 3 roti": finds the draft a new one corrects and fills in what the assistant left out, so a correction
 * never quietly removes the rest of an entry.
 */
object Corrections {

    /**
     * The entry [overlaps] or [replacesLast] points at: a draft still waiting for the same meal or workout, else the
     * newest draft. A draft the user dismissed is never corrected.
     */
    fun base(items: List<CoachItem>, replacesLast: Boolean, overlaps: (CoachItem) -> Boolean): CoachItem? =
        items.lastOrNull { it.hasDraft && it.state == DraftState.OPEN && overlaps(it) }
            ?: if (replacesLast) items.lastOrNull { it.hasDraft && it.state != DraftState.CLOSED } else null

    /** The newest entry saved in this chat that [overlaps]. */
    fun alreadySaved(items: List<CoachItem>, overlaps: (CoachItem) -> Boolean): CoachItem? =
        items.lastOrNull { it.hasDraft && it.state == DraftState.SAVED && overlaps(it) }

    /** The saved entry to remove when the correction of [base] is saved. */
    fun savedIdBehind(base: CoachItem?): Long? = when (base?.state) {
        null, DraftState.CLOSED -> null
        DraftState.OPEN -> base.replacesItemId
        else -> base.id
    }

    /** Date and meal of everything eaten in [d]. */
    fun mealKeys(d: NutritionDraftDto): Set<Pair<String, String>> =
        d.meals.map { it.date to it.meal }.toSet() + setOfNotNull(d.shake?.let { it.date to MealType.SHAKE.name })

    /** When [new] only touches meals of [old], the other meals stay in the draft. */
    fun merge(old: NutritionDraftDto, new: NutritionDraftDto): NutritionDraftDto {
        val changed = mealKeys(new)
        if (!mealKeys(old).containsAll(changed)) return new
        return new.copy(
            meals = old.meals.filter { (it.date to it.meal) !in changed } + new.meals,
            shake = new.shake ?: old.shake,
            weight = new.weight ?: old.weight,
            savedFoods = new.savedFoods
        )
    }

    /**
     * When [new] only touches exercises of [old], the other exercises stay in the draft, in their old order. New
     * exercises are added to them ("also did face pulls"), unless [new] says it replaces the old draft.
     */
    fun merge(old: WorkoutDraftDto, new: WorkoutDraftDto): WorkoutDraftDto {
        fun find(name: String, w: WorkoutDraftDto) = w.exercises.firstOrNull { WorkoutMath.sameExercise(it.name, name) }
        val added = new.exercises.filter { find(it.name, old) == null }
        if (added.isNotEmpty() && new.replacesLast) return new
        return new.copy(exercises = old.exercises.map { find(it.name, new) ?: it } + added, note = new.note.ifBlank { old.note })
    }

    /** Names of what is in [old] but no longer in [new], to warn the user. */
    fun removed(old: NutritionDraftDto, new: NutritionDraftDto): List<String> =
        (mealKeys(old) - mealKeys(new)).map { (_, meal) -> MealType.of(meal)?.label ?: meal }.distinct()

    fun removed(old: WorkoutDraftDto, new: WorkoutDraftDto): List<String> =
        old.exercises.map { it.name }.filter { n -> new.exercises.none { WorkoutMath.sameExercise(it.name, n) } }
}
