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
    val totalSets: Int,
    /** The heaviest set as written, in kg or tiles. */
    val heaviestText: String = ""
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

    /** Only the weight of a set: "7th tile", "20 kg", or "" for body weight. */
    fun weightText(set: WorkoutSetEntity): String =
        set.weightText.ifBlank { if (set.weightKg > 0) "${formatKg(set.weightKg)} kg" else "" }

    /** A logged set the way the user wrote it: "7th tile × 12", "20 kg × 9 (left)", "5 kg × 6 (drop)". */
    fun setText(set: WorkoutSetEntity): String {
        val main = if (set.weightText.isBlank()) setText(set.weightKg, set.reps) else "${set.weightText} × ${set.reps}"
        val extra = listOfNotNull(
            when (set.side) { "R" -> "right"; "L" -> "left"; else -> null },
            if (set.isDrop) "drop" else null
        )
        return if (extra.isEmpty()) main else "$main (${extra.joinToString(", ")})"
    }

    // ---------------------------------------------------------------- weights in kg or machine tiles

    enum class LoadUnit { KG, LEVEL }

    /** How heavy a set was. Machine tiles / plates are levels and are never compared with kg. */
    data class Load(val unit: LoadUnit, val value: Double)

    private val LEVEL_WORDS = Regex("""(\d+(?:\.\d+)?)\s*(?:st|nd|rd|th)?\s*(?:tile|plate|pin|stack|level)s?\b""", RegexOption.IGNORE_CASE)
    private val KG_WORDS = Regex("""(\d+(?:\.\d+)?)\s*(?:kgs?\b|kilos?\b|$)""", RegexOption.IGNORE_CASE)
    private val PLAIN_KG = Regex("""\s*\d+(?:\.\d+)?\s*(?:kgs?|kilos?)?\s*""", RegexOption.IGNORE_CASE)

    fun parseLoad(text: String): Load {
        LEVEL_WORDS.find(text)?.let { return Load(LoadUnit.LEVEL, it.groupValues[1].toDouble()) }
        KG_WORDS.find(text)?.let { return Load(LoadUnit.KG, it.groupValues[1].toDouble()) }
        return Load(LoadUnit.KG, 0.0)
    }

    fun loadOf(set: WorkoutSetEntity): Load =
        if (set.weightText.isBlank()) Load(LoadUnit.KG, set.weightKg) else parseLoad(set.weightText)

    /** Splits a written weight into what is stored: plain kg as a number, everything else also as text. */
    fun storedWeight(text: String): Pair<Double, String> {
        val clean = text.trim().take(40)
        val load = parseLoad(clean)
        return when {
            clean.isEmpty() -> 0.0 to ""
            load.unit == LoadUnit.LEVEL -> 0.0 to clean
            PLAIN_KG.matches(clean) -> load.value to ""
            else -> load.value to clean
        }
    }

    fun levelText(level: Int): String {
        val suffix = when {
            level % 100 in 11..13 -> "th"
            level % 10 == 1 -> "st"
            level % 10 == 2 -> "nd"
            level % 10 == 3 -> "rd"
            else -> "th"
        }
        return "$level$suffix tile"
    }

    /** Sets as people count them: left + right is one set and a drop set is one set. */
    fun countSets(sets: List<WorkoutSetEntity>): Int = sets.count { s ->
        !s.isDrop && !(s.side == "L" && sets.any {
            it.side == "R" && !it.isDrop && it.setNumber == s.setNumber && it.sessionId == s.sessionId && sameExercise(it.exerciseName, s.exerciseName)
        })
    }

    fun sameExercise(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)

    /** Best sets per exercise across every workout, best first by estimated one-rep max (kg lifts first). */
    fun personalBests(sets: List<WorkoutSetEntity>): List<PersonalBest> =
        sets.filter { it.reps > 0 }
            .groupBy { it.exerciseName.trim().lowercase() }
            .map { (_, all) ->
                // If an exercise was logged both ways, the way used last counts.
                val unit = loadOf(all.maxBy { it.createdAtEpochMs }).unit
                val group = all.filter { loadOf(it).unit == unit }
                val heaviest = group.maxWith(compareBy<WorkoutSetEntity> { loadOf(it).value }.thenBy { it.reps })
                val best = if (unit == LoadUnit.KG) group.maxBy { estimatedOneRepMax(loadOf(it).value, it.reps) } else heaviest
                PersonalBest(
                    exercise = group.first().exerciseName.trim(),
                    heaviestKg = heaviest.weightKg,
                    heaviestReps = heaviest.reps,
                    bestEstimatedOneRepMaxKg = if (unit == LoadUnit.KG) estimatedOneRepMax(loadOf(best).value, best.reps) else 0.0,
                    bestSetText = setText(best),
                    totalSets = countSets(all),
                    heaviestText = setText(heaviest)
                )
            }
            .sortedByDescending { it.bestEstimatedOneRepMaxKg }

    /**
     * Whether [candidate] beats every earlier set of the same exercise: more weight, more reps at the top weight, or
     * (in kg) a better estimated one-rep max. The first set ever is not called a record.
     */
    fun isPersonalRecord(candidate: WorkoutSetEntity, earlier: List<WorkoutSetEntity>): Boolean {
        val load = loadOf(candidate)
        val same = earlier.filter {
            it.id != candidate.id && it.reps > 0 && sameExercise(it.exerciseName, candidate.exerciseName) && loadOf(it).unit == load.unit
        }
        if (same.isEmpty() || candidate.reps <= 0) return false
        val top = same.maxOf { loadOf(it).value }
        val topReps = same.filter { loadOf(it).value == top }.maxOf { it.reps }
        if (load.value > top || (load.value == top && candidate.reps > topReps)) return true
        return load.unit == LoadUnit.KG &&
            estimatedOneRepMax(load.value, candidate.reps) > same.maxOf { estimatedOneRepMax(loadOf(it).value, it.reps) } + 0.01
    }

    // ---------------------------------------------------------------- when to go heavier

    enum class NextStepKind { INCREASE, STUCK }

    data class NextStep(val exercise: String, val kind: NextStepKind, val text: String)

    /** "6–10" → 6..10; null for "max time" and similar. */
    fun repRange(reps: String): IntRange? {
        val n = Regex("\\d+").findAll(reps).map { it.value.toInt() }.toList()
        return when {
            n.size >= 2 && n[1] >= n[0] -> n[0]..n[1]
            n.size == 1 -> n[0]..n[0]
            else -> null
        }
    }

    /**
     * Double progression: go heavier only when every set reached the top of the rep range at one weight.
     * [history] holds the exercise's sets per workout, newest first.
     */
    fun nextStep(name: String, targetSets: Int, targetReps: String, history: List<List<WorkoutSetEntity>>): NextStep? {
        val range = repRange(targetReps) ?: return null
        val workouts = history.map { w -> w.filter { !it.isDrop && it.reps > 0 } }.filter { it.isNotEmpty() }
        val last = workouts.firstOrNull() ?: return null
        val loads = last.map { loadOf(it) }.distinct()
        if (loads.size == 1 && countSets(last) >= targetSets && last.all { it.reps >= range.last }) {
            val load = loads.first()
            val text = when {
                load.unit == LoadUnit.LEVEL -> "${levelText(load.value.toInt())} → ${levelText(load.value.toInt() + 1)}"
                load.value <= 0 -> "Add a little weight"
                else -> "${formatKg(load.value)} → ${formatKg(load.value + 2.5)} kg"
            }
            return NextStep(name, NextStepKind.INCREASE, text)
        }
        if (workouts.size >= 3) {
            val scores = workouts.take(3).map(::score)
            val comparable = workouts.take(3).flatten().map { loadOf(it).unit }.distinct().size == 1
            if (comparable && !better(scores[0], scores[2]) && !better(scores[1], scores[2])) {
                return NextStep(name, NextStepKind.STUCK, "No progress in 3 workouts. Rest longer between sets, sleep and eat enough, or take one lighter week.")
            }
        }
        return null
    }

    /** Heaviest weight, then all reps done with it. */
    private fun score(sets: List<WorkoutSetEntity>): Pair<Double, Int> {
        val top = sets.maxOf { loadOf(it).value }
        return top to sets.filter { loadOf(it).value == top }.sumOf { it.reps }
    }

    private fun better(a: Pair<Double, Int>, b: Pair<Double, Int>) = a.first > b.first || (a.first == b.first && a.second > b.second)

    /** Sets per muscle; [musclesOf] maps a lowercase exercise name to the muscles it counts for. */
    fun setsPerMuscle(sets: List<WorkoutSetEntity>, musclesOf: Map<String, Set<String>>): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        sets.groupBy { it.exerciseName.trim().lowercase() }.forEach { (name, own) ->
            val count = countSets(own)
            musclesOf[name].orEmpty().forEach { m -> result[m] = (result[m] ?: 0) + count }
        }
        return result
    }

    /** Total weight moved (kg × reps). */
    fun volume(sets: List<WorkoutSetEntity>): Double = sets.sumOf { it.weightKg * it.reps }

    fun weekdaysOf(csv: String): Set<Int> = csv.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()

    fun weekdaysCsv(days: Set<Int>): String = days.sorted().joinToString(",")
}
