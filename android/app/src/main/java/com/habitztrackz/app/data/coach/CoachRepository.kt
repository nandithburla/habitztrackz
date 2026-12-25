package com.habitztrackz.app.data.coach

import android.util.Log
import androidx.room.withTransaction
import com.habitztrackz.app.core.apps.ToolSettings
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.tools.BodyWeightEntity
import com.habitztrackz.app.data.local.tools.CoachPlanEntity
import com.habitztrackz.app.data.local.tools.FoodLogEntity
import com.habitztrackz.app.data.local.tools.SavedFoodEntity
import com.habitztrackz.app.data.local.tools.SurplusProfileEntity
import com.habitztrackz.app.data.local.tools.WorkoutDayEntity
import com.habitztrackz.app.data.local.tools.WorkoutExerciseEntity
import com.habitztrackz.app.data.local.tools.WorkoutSessionEntity
import com.habitztrackz.app.data.local.tools.WorkoutSetEntity
import com.habitztrackz.app.data.remote.NutritionDraftDto
import com.habitztrackz.app.data.remote.WorkoutDraftDto
import com.habitztrackz.app.feature.workout.WorkoutMath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** What one Save created, so a later correction can replace exactly that. */
data class SavedNutrition(val foodIds: List<Long>, val lines: List<String>)

data class SavedWorkout(val sessionId: Long, val lines: List<String>)

/** The user's plan, and everything the Nutrition and Workout assistants read and write on the phone. */
@Singleton
class CoachRepository @Inject constructor(
    private val db: HabitzDatabase,
    private val json: Json,
    private val settings: ToolSettings,
    private val habitSync: HabitSync
) {
    private val surplus = db.surplusDao()
    private val workout = db.workoutDao()

    // ---------------------------------------------------------------- plan

    fun observePlan(): Flow<CoachPlan?> = surplus.observeCoachPlan().map { decode(it) }

    suspend fun getPlan(): CoachPlan? = decode(surplus.getCoachPlan())

    private fun decode(e: CoachPlanEntity?): CoachPlan? = e?.let { runCatching { json.decodeFromString<CoachPlan>(it.json) }.getOrNull() }

    private suspend fun savePlan(plan: CoachPlan) =
        surplus.upsertCoachPlan(CoachPlanEntity(json = json.encodeToString(plan), updatedAtEpochMs = System.currentTimeMillis()))

    suspend fun updateNutrition(change: (NutritionPlan) -> NutritionPlan) {
        val plan = getPlan() ?: return
        plan.nutrition?.let { savePlan(plan.copy(nutrition = change(it))) }
    }

    fun parsePlan(text: String): CoachPlan = CoachPlan.parse(json, text)

    /**
     * Applies the chosen parts of [new]. The split is replaced, but workouts already logged stay in History; habits
     * the user already has (same name) are linked, not duplicated.
     */
    suspend fun applyPlan(new: CoachPlan, targets: Boolean, split: Boolean, habits: Boolean) {
        val old = getPlan()
        val oldIds = old?.habits.orEmpty().associate { it.key to it.habitId }
        val linked = if (habits) habitSync.link(new.habits.map { it.copy(habitId = oldIds[it.key]) }) else old?.habits.orEmpty()
        db.withTransaction {
            if (targets) new.nutrition?.profile?.let { p ->
                val latest = surplus.getAllWeights().lastOrNull()?.weightKg ?: p.weightKg
                surplus.upsertProfile(
                    (surplus.getProfile() ?: SurplusProfileEntity()).copy(
                        id = 1, sex = p.sex, age = p.age, heightCm = p.heightCm, weightKg = latest, activity = p.activity,
                        updatedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
            if (split && !new.workout?.days.isNullOrEmpty()) {
                workout.deleteAllDays()
                new.workout!!.days.forEachIndexed { i, d ->
                    workout.insertDayWithExercises(
                        WorkoutDayEntity(name = d.name.take(30), sortOrder = i, weekdays = WorkoutMath.weekdaysCsv(d.weekdays.filter { it in 1..7 }.toSet())),
                        d.exercises.map { e ->
                            WorkoutExerciseEntity(
                                dayId = 0, name = e.name.take(50), targetSets = e.sets.coerceIn(1, 12), targetReps = e.reps.take(12),
                                restSeconds = e.restSeconds.coerceIn(15, 600), sortOrder = 0,
                                muscles = e.muscles.joinToString(",") { it.trim().lowercase() }, startWeight = e.weight.take(40)
                            )
                        }
                    )
                }
            }
            savePlan(
                CoachPlan(
                    format = CoachPlan.FORMAT,
                    nutrition = if (targets) new.nutrition ?: old?.nutrition else old?.nutrition,
                    workout = if (split) new.workout ?: old?.workout else old?.workout,
                    habits = linked
                )
            )
        }
        if (split) settings.splitSeeded = true
    }

    /** Back to the calculated numbers; the split and habits stay. */
    suspend fun removeTargets() {
        getPlan()?.let { savePlan(it.copy(nutrition = null)) }
    }

    /** Ticking a habit must never make a saved entry look failed, or the user would save it twice. */
    private suspend fun tick(plan: CoachPlan?, date: LocalDate, alsoDone: Set<String> = emptySet()) {
        try {
            habitSync.sync(plan, date, alsoDone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("CoachRepository", "Habits not ticked: ${e.javaClass.simpleName}")
        }
    }

    // ---------------------------------------------------------------- food

    suspend fun addFood(date: LocalDate, name: String, calories: Int, proteinG: Int, meal: MealType?) {
        if (calories <= 0 && proteinG <= 0) return
        surplus.insertFood(
            FoodLogEntity(
                dateIso = date.toString(), name = name.trim().take(80), calories = calories.coerceIn(0, 10_000),
                proteinG = proteinG.coerceIn(0, 1_000), createdAtEpochMs = System.currentTimeMillis(), meal = meal?.name.orEmpty()
            )
        )
        tick(getPlan(), date)
    }

    /** Logs the plan's shake; [portion] 0.5 is half of it. */
    suspend fun logShake(date: LocalDate, portion: Double, creatine: Boolean = true): Long? {
        val plan = getPlan()
        val shake = plan?.nutrition?.shake ?: return null
        fun part(v: Double) = (v * portion).roundToInt()
        val id = surplus.insertFood(
            FoodLogEntity(
                dateIso = date.toString(), name = shake.name, calories = part(shake.calories.toDouble()), proteinG = part(shake.proteinG),
                createdAtEpochMs = System.currentTimeMillis(), meal = MealType.SHAKE.name,
                amount = if (portion == 1.0) "" else if (portion == 0.5) "half" else "× ${WorkoutMath.formatKg(portion)}",
                carbsG = part(shake.carbsG), fatG = part(shake.fatG)
            )
        )
        tick(plan, date, if (creatine) setOf(HabitKeys.CREATINE) else emptySet())
        return id
    }

    suspend fun logWeight(date: LocalDate, kg: Double) {
        if (kg !in 20.0..400.0) return
        val now = System.currentTimeMillis()
        surplus.upsertWeight(BodyWeightEntity(date.toString(), kg, now))
        // The calculated plan follows the newest weigh-in.
        if (surplus.getAllWeights().lastOrNull()?.dateIso == date.toString()) {
            surplus.getProfile()?.let { surplus.upsertProfile(it.copy(weightKg = kg, updatedAtEpochMs = now)) }
        }
        tick(getPlan(), date)
    }

    /** Saves a checked draft. [replace] is what an earlier Save created and this one corrects. */
    suspend fun saveNutrition(draft: NutritionDraftDto, replace: SavedNutrition?): SavedNutrition {
        replace?.foodIds?.forEach { surplus.deleteFood(it) }
        val ids = mutableListOf<Long>()
        val dates = mutableSetOf<LocalDate>()
        val base = System.currentTimeMillis()
        draft.meals.forEach { m ->
            val date = date(m.date)
            dates += date
            m.items.forEach { i ->
                ids += surplus.insertFood(
                    FoodLogEntity(
                        dateIso = date.toString(), name = i.name.take(80), calories = i.calories.roundToInt(), proteinG = i.proteinG.roundToInt(),
                        // One millisecond apart, so the order stays and backups can tell the entries apart.
                        createdAtEpochMs = base + ids.size, meal = m.meal, amount = i.amount.take(60),
                        carbsG = i.carbsG.roundToInt(), fatG = i.fatG.roundToInt(), estimated = i.estimated
                    )
                )
            }
        }
        draft.shake?.let { s -> logShake(date(s.date), s.portion, s.creatine)?.let { ids += it; dates += date(s.date) } }
        draft.weight?.let { logWeight(date(it.date), it.kg) }
        draft.savedFoods.forEach { f ->
            surplus.deleteSavedFoodNamed(f.name)
            surplus.insertSavedFood(
                SavedFoodEntity(
                    name = f.name.take(80), amount = f.amount.take(60), calories = f.calories.roundToInt(), proteinG = f.proteinG.roundToInt(),
                    carbsG = f.carbsG.roundToInt(), fatG = f.fatG.roundToInt()
                )
            )
        }
        val plan = getPlan()
        dates.forEach { tick(plan, it) }

        val lines = mutableListOf<String>()
        val target = plan?.nutrition?.calories to plan?.nutrition?.proteinG
        dates.sorted().forEach { d ->
            val day = surplus.getFood(d.toString())
            val total = day.totals()
            val name = when (d) { LocalDate.now() -> "Today"; LocalDate.now().minusDays(1) -> "Yesterday"; else -> d.toString() }
            lines += "$name: %,d".format(total.calories) + (target.first?.let { " / %,d".format(it) } ?: "") + " kcal, " +
                "${total.proteinG}" + (target.second?.let { " / $it" } ?: "") + " g protein."
            draft.meals.filter { date(it.date) == d }.mapNotNull { MealType.of(it.meal) }.distinct().forEach { meal ->
                NutritionCoach.plateVerdict(meal, day.filter { it.meal == meal.name }.totals())?.let { lines += "${meal.label}: $it" }
            }
        }
        draft.weight?.let { lines += "Weight ${WorkoutMath.formatKg(it.kg)} kg saved." }
        if (draft.savedFoods.isNotEmpty()) lines += "I'll remember: ${draft.savedFoods.joinToString { it.name }}."
        return SavedNutrition(ids, lines)
    }

    /** Meals in [draft] that already have food logged, so the user knows this adds to them. */
    suspend fun alreadyLogged(draft: NutritionDraftDto): List<String> = draft.meals.mapNotNull { m ->
        val had = surplus.getFood(date(m.date).toString()).filter { it.meal == m.meal }
        if (had.isEmpty()) null else "${MealType.of(m.meal)?.label ?: "This meal"} already has ${had.sumOf { it.calories }} kcal. Saving adds to it."
    } + listOfNotNull(
        draft.shake?.let { s ->
            if (surplus.getFood(date(s.date).toString()).any { it.meal == MealType.SHAKE.name }) "A shake is already logged. Saving adds to it." else null
        }
    )

    // ---------------------------------------------------------------- workouts

    /** A finished workout with the same name on the same day, which a new log would repeat. */
    suspend fun sameWorkout(draft: WorkoutDraftDto): WorkoutSessionEntity? = workout.getAllSessions().lastOrNull {
        it.dateIso == date(draft.date).toString() && WorkoutMath.sameExercise(it.dayName, draft.day)
    }

    suspend fun saveWorkout(draft: WorkoutDraftDto, replaceSessionId: Long?): SavedWorkout {
        val date = date(draft.date)
        val day = workout.getDays().firstOrNull { WorkoutMath.sameExercise(it.name, draft.day) }
        val started = date.atTime(LocalTime.now()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val sessionId = db.withTransaction {
            replaceSessionId?.let { workout.deleteSession(it) }
            // A pasted log has no duration, so it ends when it starts.
            val id = workout.insertSession(
                WorkoutSessionEntity(
                    dayId = day?.id, dayName = day?.name ?: draft.day, dateIso = date.toString(),
                    startedAtEpochMs = started, finishedAtEpochMs = started, note = draft.note
                )
            )
            var n = 0L
            draft.exercises.forEach { e ->
                e.sets.forEach { s ->
                    val (kg, text) = WorkoutMath.storedWeight(s.weight)
                    workout.insertSet(
                        WorkoutSetEntity(
                            sessionId = id, exerciseName = e.name, setNumber = s.set, weightKg = kg, reps = s.reps,
                            createdAtEpochMs = started + n++, weightText = text, side = s.side, isDrop = s.drop
                        )
                    )
                }
            }
            id
        }
        tick(getPlan(), date)
        return SavedWorkout(sessionId, workoutFeedback(sessionId))
    }

    suspend fun workoutFinished(date: LocalDate) = tick(getPlan(), date)

    /** Records and next steps after a workout; one short line each. */
    suspend fun workoutFeedback(sessionId: Long): List<String> {
        val session = workout.getSession(sessionId) ?: return emptyList()
        val all = workout.getAllSets()
        val order = workout.getAllSessions().filter { it.startedAtEpochMs <= session.startedAtEpochMs }.sortedByDescending { it.startedAtEpochMs }
        val earlierIds = order.map { it.id }.toSet() - sessionId
        val plans = workout.getAllExercises()
        val lines = mutableListOf<String>()
        all.filter { it.sessionId == sessionId }.groupBy { it.exerciseName }.forEach { (name, own) ->
            val history = all.filter { it.sessionId in earlierIds && WorkoutMath.sameExercise(it.exerciseName, name) }
            own.filter { WorkoutMath.isPersonalRecord(it, history) }.maxWithOrNull(compareBy({ WorkoutMath.loadOf(it).value }, { it.reps }))
                ?.let { lines += "New best: $name ${WorkoutMath.setText(it)}" }
            val plan = plans.firstOrNull { WorkoutMath.sameExercise(it.name, name) && it.dayId == session.dayId }
                ?: plans.firstOrNull { WorkoutMath.sameExercise(it.name, name) }
            if (plan != null) {
                val perWorkout = order.map { s -> all.filter { it.sessionId == s.id && WorkoutMath.sameExercise(it.exerciseName, name) } }
                WorkoutMath.nextStep(name, plan.targetSets, plan.targetReps, perWorkout)?.let {
                    lines += if (it.kind == WorkoutMath.NextStepKind.INCREASE) "Go heavier next time: $name ${it.text}" else "$name: ${it.text}"
                }
            }
        }
        if (lines.isEmpty()) lines += "Keep the same weights until every set reaches the top of its rep range."
        return lines
    }

    // ---------------------------------------------------------------- what the assistants may see

    suspend fun nutritionContext(): JsonObject {
        val today = LocalDate.now()
        val plan = getPlan()?.nutrition
        val eaten = surplus.getFood(today.toString())
        val total = eaten.totals()
        val yesterday = surplus.getFood(today.minusDays(1).toString())
        val saved = surplus.getSavedFoods()
        val weights = surplus.getAllWeights()
        fun JsonObjectBuilder.foods(key: String, list: List<FoodLogEntity>) = putJsonArray(key) {
            list.takeLast(30).forEach { f ->
                addJsonObject {
                    put("meal", f.meal); put("name", f.name); put("amount", f.amount)
                    put("calories", f.calories); put("protein_g", f.proteinG); put("carbs_g", f.carbsG); put("fat_g", f.fatG)
                }
            }
        }
        return buildJsonObject {
            if (plan != null) {
                putJsonObject("targets") {
                    put("calories", plan.calories); put("protein_g", plan.proteinG); put("carbs_g", plan.carbsG); put("fat_g", plan.fatG)
                }
                putJsonObject("left_today") {
                    put("calories", plan.calories - total.calories); put("protein_g", plan.proteinG - total.proteinG)
                }
                putJsonObject("plate") {
                    put("circle_ml", plan.plate.circleMl); put("small_rectangle_ml", plan.plate.smallMl); put("large_rectangle_ml", plan.plate.largeMl)
                }
                put("advice", NutritionCoach.weekly(plan, weights, today).text)
                plan.shake?.let { s ->
                    putJsonObject("shake") { put("name", s.name); put("calories", s.calories); put("protein_g", s.proteinG) }
                }
            }
            NutritionCoach.weekAverage(weights, today, 0)?.let { put("average_weight_kg", (it * 10).roundToInt() / 10.0) }
            foods("today", eaten)
            foods("yesterday", yesterday)
            putJsonArray("saved_foods") {
                saved.take(40).forEach { f ->
                    addJsonObject {
                        put("name", f.name); put("amount", f.amount); put("calories", f.calories)
                        put("protein_g", f.proteinG); put("carbs_g", f.carbsG); put("fat_g", f.fatG)
                    }
                }
            }
        }
    }

    suspend fun workoutContext(): JsonObject {
        val today = LocalDate.now()
        val sessions = workout.getAllSessions().sortedByDescending { it.startedAtEpochMs }
        val sets = workout.getAllSets()
        val days = workout.getDays()
        val allExercises = workout.getAllExercises()
        val exercises = allExercises.groupBy { it.dayId }
        return buildJsonObject {
            putJsonArray("split") {
                days.forEach { d ->
                    addJsonObject {
                        put("day", d.name)
                        putJsonArray("weekdays") { WorkoutMath.weekdaysOf(d.weekdays).forEach { add(it) } }
                        putJsonArray("exercises") {
                            exercises[d.id].orEmpty().forEach { e -> addJsonObject { put("name", e.name); put("target", "${e.targetSets}x${e.targetReps}") } }
                        }
                    }
                }
            }
            putJsonArray("best_sets") {
                WorkoutMath.personalBests(sets).take(30).forEach { add("${it.exercise}: ${it.heaviestText}") }
            }
            putJsonArray("recent_workouts") {
                sessions.take(3).forEach { s ->
                    add("${s.dateIso} ${s.dayName}: " + sets.filter { it.sessionId == s.id }.groupBy { it.exerciseName }
                        .entries.joinToString("; ") { (n, own) -> n + " " + own.joinToString(", ") { WorkoutMath.setText(it) } }.take(900))
                }
            }
            putJsonObject("sets_this_week") {
                weekMuscleSets(today, sessions, sets, allExercises).forEach { (m, n) -> put(m, n) }
            }
        }
    }

    private fun date(iso: String): LocalDate =
        runCatching { LocalDate.parse(iso.take(10)) }.getOrNull()?.takeIf { !it.isAfter(LocalDate.now()) } ?: LocalDate.now()

    companion object {
        /** Sets per muscle from Monday to Sunday of the week of [today]. */
        fun weekMuscleSets(
            today: LocalDate, sessions: List<WorkoutSessionEntity>, sets: List<WorkoutSetEntity>, exercises: List<WorkoutExerciseEntity>
        ): Map<String, Int> {
            val monday = today.minusDays(today.dayOfWeek.value - 1L)
            val ids = sessions.filter { s ->
                val d = runCatching { LocalDate.parse(s.dateIso) }.getOrNull()
                d != null && !d.isBefore(monday) && !d.isAfter(monday.plusDays(6))
            }.map { it.id }.toSet()
            val muscles = exercises.filter { it.muscles.isNotBlank() }.groupBy { it.name.trim().lowercase() }
                .mapValues { (_, l) -> l.flatMap { it.muscles.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }.toSet() }
            return WorkoutMath.setsPerMuscle(sets.filter { it.sessionId in ids }, muscles)
        }
    }
}
