package com.habitztrackz.app.feature.workout

import com.habitztrackz.app.data.local.tools.WorkoutSetEntity
import kotlin.math.roundToInt

/** One exercise in a split template. */
data class TemplateExercise(val name: String, val sets: Int, val reps: String, val restSeconds: Int)

data class TemplateDay(val name: String, val weekdays: List<Int>, val exercises: List<TemplateExercise>)

data class PersonalBest(
    val exercise: String,
    val heaviestKg: Double,
    val heaviestReps: Int,
    val bestEstimatedOneRepMaxKg: Double,
    val bestSetText: String,
    val totalSets: Int
)

object WorkoutMath {

    private const val COMPOUND_REST = 150
    private const val ACCESSORY_REST = 90

    /** Push / Pull / Legs / Upper / Lower, Monday to Saturday with Thursday and Sunday off. */
    val PPLUL: List<TemplateDay> = listOf(
        TemplateDay(
            "Push", listOf(1),
            listOf(
                TemplateExercise("Barbell bench press", 4, "6–8", COMPOUND_REST),
                TemplateExercise("Overhead press", 3, "8–10", COMPOUND_REST),
                TemplateExercise("Incline dumbbell press", 3, "8–12", ACCESSORY_REST),
                TemplateExercise("Lateral raise", 3, "12–15", ACCESSORY_REST),
                TemplateExercise("Triceps pushdown", 3, "10–12", ACCESSORY_REST)
            )
        ),
        TemplateDay(
            "Pull", listOf(2),
            listOf(
                TemplateExercise("Pull-up", 3, "6–10", COMPOUND_REST),
                TemplateExercise("Barbell row", 3, "8–10", COMPOUND_REST),
                TemplateExercise("Lat pulldown", 3, "10–12", ACCESSORY_REST),
                TemplateExercise("Face pull", 3, "12–15", ACCESSORY_REST),
                TemplateExercise("Barbell curl", 3, "10–12", ACCESSORY_REST)
            )
        ),
        TemplateDay(
            "Legs", listOf(3),
            listOf(
                TemplateExercise("Back squat", 4, "6–8", COMPOUND_REST),
                TemplateExercise("Romanian deadlift", 3, "8–10", COMPOUND_REST),
                TemplateExercise("Leg press", 3, "10–12", ACCESSORY_REST),
                TemplateExercise("Leg curl", 3, "10–12", ACCESSORY_REST),
                TemplateExercise("Standing calf raise", 4, "12–15", ACCESSORY_REST)
            )
        ),
        TemplateDay(
            "Upper", listOf(5),
            listOf(
                TemplateExercise("Incline bench press", 4, "6–8", COMPOUND_REST),
                TemplateExercise("Seated cable row", 3, "8–10", COMPOUND_REST),
                TemplateExercise("Dumbbell shoulder press", 3, "8–10", ACCESSORY_REST),
                TemplateExercise("Chin-up", 3, "8–10", ACCESSORY_REST),
                TemplateExercise("Dumbbell curl", 2, "10–12", ACCESSORY_REST),
                TemplateExercise("Overhead triceps extension", 2, "10–12", ACCESSORY_REST)
            )
        ),
        TemplateDay(
            "Lower", listOf(6),
            listOf(
                TemplateExercise("Deadlift", 3, "4–6", COMPOUND_REST),
                TemplateExercise("Bulgarian split squat", 3, "8–10", COMPOUND_REST),
                TemplateExercise("Hip thrust", 3, "8–10", ACCESSORY_REST),
                TemplateExercise("Leg extension", 3, "12–15", ACCESSORY_REST),
                TemplateExercise("Seated calf raise", 3, "12–15", ACCESSORY_REST)
            )
        )
    )

    /** Epley formula; a single rep is the weight itself. */
    fun estimatedOneRepMax(weightKg: Double, reps: Int): Double =
        if (reps <= 1) weightKg else weightKg * (1 + reps / 30.0)

    fun formatKg(kg: Double): String =
        if (kg % 1.0 == 0.0) kg.toInt().toString() else ((kg * 100).roundToInt() / 100.0).toString()

    fun setText(weightKg: Double, reps: Int): String =
        if (weightKg <= 0.0) "$reps reps" else "${formatKg(weightKg)} kg × $reps"

    /** Best sets per exercise across every workout, best first by estimated one-rep max. */
    fun personalBests(sets: List<WorkoutSetEntity>): List<PersonalBest> =
        sets.filter { it.reps > 0 }
            .groupBy { it.exerciseName.trim().lowercase() }
            .map { (_, group) ->
                val heaviest = group.maxWith(compareBy<WorkoutSetEntity> { it.weightKg }.thenBy { it.reps })
                val best = group.maxBy { estimatedOneRepMax(it.weightKg, it.reps) }
                PersonalBest(
                    exercise = group.first().exerciseName.trim(),
                    heaviestKg = heaviest.weightKg,
                    heaviestReps = heaviest.reps,
                    bestEstimatedOneRepMaxKg = estimatedOneRepMax(best.weightKg, best.reps),
                    bestSetText = setText(best.weightKg, best.reps),
                    totalSets = group.size
                )
            }
            .sortedByDescending { it.bestEstimatedOneRepMaxKg }

    /**
     * Whether [candidate] beats every earlier set of the same exercise (by weight, or by estimated one-rep max
     * for the same weight with more reps). The first set ever is not called a record.
     */
    fun isPersonalRecord(candidate: WorkoutSetEntity, earlier: List<WorkoutSetEntity>): Boolean {
        val same = earlier.filter {
            it.id != candidate.id && it.exerciseName.trim().equals(candidate.exerciseName.trim(), ignoreCase = true) && it.reps > 0
        }
        if (same.isEmpty() || candidate.reps <= 0) return false
        val bestE1rm = same.maxOf { estimatedOneRepMax(it.weightKg, it.reps) }
        val heaviest = same.maxOf { it.weightKg }
        return candidate.weightKg > heaviest || estimatedOneRepMax(candidate.weightKg, candidate.reps) > bestE1rm + 0.01
    }

    /** Total weight moved (kg × reps). */
    fun volume(sets: List<WorkoutSetEntity>): Double = sets.sumOf { it.weightKg * it.reps }

    fun weekdaysOf(csv: String): Set<Int> = csv.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()

    fun weekdaysCsv(days: Set<Int>): String = days.sorted().joinToString(",")
}
