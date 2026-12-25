package com.habitztrackz.app.data.coach

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The user's own plan: targets, daily shake, workout split and habits. It is imported from a file and stays on the
 * phone; the app itself ships without anyone's plan. Only [NutritionPlan.notes] / [WorkoutPlan.notes] are sent to
 * the assistant, so they should not contain a name or other personal details.
 */
@Serializable
data class CoachPlan(
    val format: String = "",
    val version: Int = 1,
    val nutrition: NutritionPlan? = null,
    val workout: WorkoutPlan? = null,
    val habits: List<PlanHabit> = emptyList()
) {
    companion object {
        const val FORMAT = "habitztrackz-plan"
        const val MAX_CHARS = 200_000

        /** Reads a plan file. Throws [IllegalArgumentException] with a message for the user when it is not one. */
        fun parse(json: Json, text: String): CoachPlan {
            require(text.length <= MAX_CHARS) { "This file is too big to be a plan." }
            val plan = runCatching { json.decodeFromString<CoachPlan>(text.trim().removePrefix("\uFEFF")) }.getOrNull()
            require(plan != null && plan.format == FORMAT) { "This isn't a HabitzTrackz plan file." }
            require(plan.version == 1) { "This plan needs a newer version of the app." }
            plan.nutrition?.let { n ->
                require(n.calories in 800..8000 && n.proteinG in 20..500) { "The calorie or protein target in this plan looks wrong." }
            }
            return plan
        }

        fun withoutHabitIds(json: Json, text: String): String = runCatching {
            val plan = json.decodeFromString<CoachPlan>(text)
            json.encodeToString(plan.copy(habits = plan.habits.map { it.copy(habitId = null) }))
        }.getOrDefault(text)
    }
}

@Serializable
data class PlanProfile(
    val sex: String = "MALE",
    val age: Int = 25,
    @SerialName("height_cm") val heightCm: Double = 170.0,
    @SerialName("weight_kg") val weightKg: Double = 65.0,
    val activity: String = "MODERATE"
)

/**
 * How much each part of the user's 5-part steel mess plate holds when full. The defaults fit the usual 34 × 26 cm
 * plate: sellers give 5 oz (148 ml) per circle, and by area the rectangles hold about 2 and 4.4 times that.
 */
@Serializable
data class PlateSizes(
    @SerialName("circle_ml") val circleMl: Int = 150,
    @SerialName("small_rectangle_ml") val smallMl: Int = 300,
    @SerialName("large_rectangle_ml") val largeMl: Int = 650
) {
    val isValid: Boolean get() = listOf(circleMl, smallMl, largeMl).all { it in 30..3000 }
}

@Serializable
data class NutritionPlan(
    val profile: PlanProfile? = null,
    val calories: Int,
    @SerialName("protein_g") val proteinG: Int,
    @SerialName("fat_g") val fatG: Int = 0,
    @SerialName("carbs_g") val carbsG: Int = 0,
    /** Average weight the calorie target was set for; every ~5 kg above it, the target should rise. */
    @SerialName("start_weight_kg") val startWeightKg: Double = 0.0,
    @SerialName("goal_weight_kg") val goalWeightKg: Double = 0.0,
    @SerialName("gain_min_kg") val gainMinKg: Double = 0.2,
    @SerialName("gain_max_kg") val gainMaxKg: Double = 0.4,
    @SerialName("protein_raise_at_kg") val proteinRaiseAtKg: Double = 0.0,
    @SerialName("protein_raise_to_g") val proteinRaiseToG: Int = 0,
    val shake: ShakePlan? = null,
    val notes: String = "",
    val plate: PlateSizes = PlateSizes(),
    /** The last day the user accepted a calorie change; the scale needs time before the next one. */
    @SerialName("adjusted_on") val adjustedOnIso: String = ""
)

@Serializable
data class ShakePlan(val name: String = "Daily shake", val items: List<ShakeItem> = emptyList()) {
    val calories: Int get() = items.sumOf { it.calories }.toInt()
    val proteinG: Double get() = items.sumOf { it.proteinG }
    val carbsG: Double get() = items.sumOf { it.carbsG }
    val fatG: Double get() = items.sumOf { it.fatG }
}

@Serializable
data class ShakeItem(
    val name: String,
    val amount: String = "",
    val calories: Double = 0.0,
    @SerialName("protein_g") val proteinG: Double = 0.0,
    @SerialName("carbs_g") val carbsG: Double = 0.0,
    @SerialName("fat_g") val fatG: Double = 0.0
)

@Serializable
data class WorkoutPlan(
    val days: List<PlanDay> = emptyList(),
    @SerialName("weekly_sets") val weeklySets: Map<String, Int> = emptyMap(),
    val notes: String = ""
)

@Serializable
data class PlanDay(val name: String, val weekdays: List<Int> = emptyList(), val exercises: List<PlanExercise> = emptyList())

@Serializable
data class PlanExercise(
    val name: String,
    val muscles: List<String> = emptyList(),
    val sets: Int = 3,
    val reps: String = "8–12",
    @SerialName("rest_seconds") val restSeconds: Int = 90,
    val weight: String = ""
)

/** A habit from the plan. [key] is one of [HabitKeys]; those with a rule are ticked from the logs. */
@Serializable
data class PlanHabit(
    val key: String,
    val name: String,
    val description: String = "",
    val type: String = "YES_NO",
    val target: Double = 1.0,
    val unit: String = "",
    /** DAILY, WEEKDAYS, WEEKLY (times per week) or MONTHLY (day of the month). */
    val schedule: String = "DAILY",
    val weekdays: List<Int> = emptyList(),
    @SerialName("times_per_week") val timesPerWeek: Int = 3,
    @SerialName("month_day") val monthDay: Int = 1,
    @SerialName("reminder_minutes") val reminderMinutes: Int? = null,
    @SerialName("habit_id") val habitId: Long? = null
)

object HabitKeys {
    const val SHAKE = "shake"
    const val CREATINE = "creatine"
    const val MEALS = "meals"
    const val CALORIES = "calories"
    const val PROTEIN = "protein"
    const val GYM = "gym"
    const val WEIGH_IN = "weigh_in"
}
