package com.habitztrackz.app

import com.habitztrackz.app.data.coach.CoachPlan
import com.habitztrackz.app.data.coach.CoachRepository
import com.habitztrackz.app.data.coach.FoodTotals
import com.habitztrackz.app.data.coach.MealType
import com.habitztrackz.app.data.coach.NutritionCoach
import com.habitztrackz.app.data.coach.NutritionPlan
import com.habitztrackz.app.data.coach.PlateSizes
import com.habitztrackz.app.data.local.tools.BodyWeightEntity
import com.habitztrackz.app.data.local.tools.SurplusProfileEntity
import com.habitztrackz.app.data.local.tools.WorkoutExerciseEntity
import com.habitztrackz.app.data.local.tools.WorkoutSessionEntity
import com.habitztrackz.app.data.local.tools.WorkoutSetEntity
import com.habitztrackz.app.data.remote.FoodItemDto
import com.habitztrackz.app.data.remote.MealEntryDto
import com.habitztrackz.app.data.remote.NutritionDraftDto
import com.habitztrackz.app.data.remote.ShakeEntryDto
import com.habitztrackz.app.data.remote.WorkoutDraftDto
import com.habitztrackz.app.data.remote.WorkoutExerciseDto
import com.habitztrackz.app.data.remote.WorkoutSetDto
import com.habitztrackz.app.feature.coach.CoachItem
import com.habitztrackz.app.feature.coach.Corrections
import com.habitztrackz.app.feature.coach.DraftState
import com.habitztrackz.app.feature.surplus.SurplusMath
import com.habitztrackz.app.feature.workout.WorkoutMath
import com.habitztrackz.app.feature.workout.WorkoutMath.NextStepKind
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Rules behind the user's own plan: weekly advice, tiles and kg, going heavier, sets per muscle. */
class CoachTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val today = LocalDate.of(2026, 12, 25)
    private val plan = NutritionPlan(
        calories = 2700, proteinG = 100, fatG = 70, carbsG = 417, startWeightKg = 70.0, goalWeightKg = 80.0,
        gainMinKg = 0.3, gainMaxKg = 0.4, proteinRaiseAtKg = 76.0, proteinRaiseToG = 120
    )

    /** One weigh-in in each week, newest first. */
    private fun weeks(vararg kg: Double) = kg.mapIndexed { i, w -> BodyWeightEntity(today.minusWeeks(i.toLong()).toString(), w) }

    private fun set(exercise: String, weight: String, reps: Int, number: Int = 1, session: Long = 1, side: String = "", drop: Boolean = false, id: Long = 0): WorkoutSetEntity {
        val (kg, text) = WorkoutMath.storedWeight(weight)
        return WorkoutSetEntity(id, session, exercise, number, kg, reps, session * 1000 + number, text, side, drop)
    }

    // ---------------------------------------------------------------- food

    @Test
    fun weeklyAdviceFollowsTheRules() {
        fun advice(vararg kg: Double, p: NutritionPlan = plan) = NutritionCoach.weekly(p, weeks(*kg), today)
        assertEquals("Keep weighing in", advice(70.0).verdict)
        assertEquals("On track", advice(70.35, 70.0).verdict)
        assertEquals("A little slow", advice(70.2, 70.0).verdict)
        assertEquals("A little fast", advice(70.6, 70.0).verdict)
        assertEquals(2550, advice(70.9, 70.0).newCalories)
        // One flat week is not enough; two in a row are.
        assertNull(advice(70.0, 70.0).newCalories)
        assertNull(advice(70.3, 70.3, 70.0).newCalories)
        assertEquals(2900, advice(70.0, 70.0, 70.0).newCalories)
        // After a change the scale gets two weeks before the next one.
        assertNull(advice(70.0, 70.0, 70.0, p = plan.copy(adjustedOnIso = today.minusDays(5).toString())).newCalories)
        assertEquals(2850, advice(75.35, 75.0).newCalories)
        assertEquals(120, advice(76.4, 76.05).newProteinG)
        assertNull(advice(75.0, 74.7).newProteinG)
    }

    @Test
    fun ownTargetsReplaceTheCalculatedOnes() {
        val profile = SurplusProfileEntity(sex = "MALE", age = 30, heightCm = 180.0, weightKg = 70.0, activity = "MODERATE")
        val own = SurplusMath.plan(profile, plan)
        assertEquals(listOf(2700, 100, 417, 70), listOf(own.target, own.proteinG, own.carbsG, own.fatG))
        assertEquals(2700, own.maintenance + own.surplus)
        assertEquals(SurplusMath.plan(profile), SurplusMath.plan(profile, null))
    }

    @Test
    fun platesAndEveningFix() {
        // 250 g rice, 2 roti, dal bowl, sabzi and curd.
        assertEquals("Good plate.", NutritionCoach.plateVerdict(MealType.LUNCH, FoodTotals(965, 29, 0, 0)))
        assertTrue(NutritionCoach.plateVerdict(MealType.DINNER, FoodTotals(500, 12, 0, 0))!!.startsWith("Light plate"))
        assertNull(NutritionCoach.plateVerdict(MealType.BREAKFAST, FoodTotals(300, 5, 0, 0)))
        assertNull(NutritionCoach.eveningFix(400, 20, hadSoyaToday = false))
        assertTrue(NutritionCoach.eveningFix(170, 26, hadSoyaToday = false)!!.contains("soya"))
        // Never more than one serving of soya a day.
        assertFalse(NutritionCoach.eveningFix(170, 26, hadSoyaToday = true)!!.contains("soya"))
        assertEquals(29, NutritionCoach.weeksToGoal(plan, 70.0))
        assertNull(NutritionCoach.weeksToGoal(plan, 80.5))
    }

    @Test
    fun onlyRealPlanFilesAreAccepted() {
        val text = """{"format":"habitztrackz-plan","version":1,"nutrition":{"calories":2500,"protein_g":110,
            "shake":{"items":[{"name":"Milk","calories":250,"protein_g":13},{"name":"Oats","calories":190,"protein_g":12}]}},
            "habits":[{"key":"shake","name":"Shake","habit_id":4}],"something_new":true}"""
        val p = CoachPlan.parse(json, text)
        assertEquals(440, p.nutrition!!.shake!!.calories)
        assertEquals(25.0, p.nutrition!!.shake!!.proteinG, 0.0)
        // Plans saved before v1.5.1 have no plate; they get the usual sizes.
        assertEquals(PlateSizes(150, 300, 650), p.nutrition!!.plate)
        assertFalse(PlateSizes(0, 300, 650).isValid)
        // Restored backups must not point at another habit that got the same id.
        assertNull(CoachPlan.parse(json, CoachPlan.withoutHabitIds(json, text)).habits.single().habitId)
        listOf("hello", "{}", """{"format":"other"}""", text.replace("2500", "25"), text.replace("\"version\":1", "\"version\":2")).forEach { bad ->
            assertThrows(IllegalArgumentException::class.java) { CoachPlan.parse(json, bad) }
        }
    }

    // ---------------------------------------------------------------- corrections

    private fun meals(vararg m: Pair<String, Double>, last: Boolean = false) = NutritionDraftDto(
        meals = m.map { (meal, kcal) -> MealEntryDto("2026-12-25", meal, listOf(FoodItemDto("Roti", calories = kcal))) }, replacesLast = last
    )

    private fun item(id: Long, draft: NutritionDraftDto, state: DraftState, replaces: Long? = null) =
        CoachItem(id, false, "", nutrition = draft, state = state, replacesItemId = replaces)

    @Test
    fun correctionFindsTheRightEntry() {
        val breakfast = item(1, meals("BREAKFAST" to 300.0), DraftState.SAVED)
        val lunch = item(2, meals("LUNCH" to 200.0), DraftState.OPEN)
        fun base(items: List<CoachItem>, meal: String, last: Boolean) = Corrections.base(items, last) { i ->
            Corrections.mealKeys(i.nutrition!!).any { it.second == meal }
        }
        // Correcting the lunch that is still waiting must not touch the saved breakfast, whatever the assistant claims.
        assertEquals(2L, base(listOf(breakfast, lunch), "LUNCH", last = true)?.id)
        assertNull(Corrections.savedIdBehind(lunch))
        assertEquals(1L, Corrections.savedIdBehind(base(listOf(breakfast), "BREAKFAST", last = true)))
        // The same meal again without "replaces" adds to it; the card says so.
        assertNull(base(listOf(breakfast), "BREAKFAST", last = false))
        assertEquals(1L, Corrections.alreadySaved(listOf(breakfast, lunch)) { true }?.id)
        // Correcting a correction still replaces the entry that was saved first.
        assertEquals(1L, Corrections.savedIdBehind(item(3, meals("BREAKFAST" to 400.0), DraftState.OPEN, replaces = 1)))
        assertNull(base(listOf(item(4, meals("LUNCH" to 1.0), DraftState.CLOSED)), "LUNCH", last = true))
    }

    @Test
    fun correctingOneMealKeepsTheOthers() {
        val old = meals("BREAKFAST" to 300.0, "LUNCH" to 200.0).copy(shake = ShakeEntryDto("2026-12-25", 1.0))
        val fixed = Corrections.merge(old, meals("LUNCH" to 300.0, last = true))
        assertEquals(listOf("BREAKFAST" to 300.0, "LUNCH" to 300.0), fixed.meals.map { it.meal to it.items.single().calories })
        assertNotNull(fixed.shake)
        // "That was dinner": the draft is taken as it is, and what disappears is named.
        val moved = Corrections.merge(old, meals("DINNER" to 200.0))
        assertEquals(listOf("DINNER"), moved.meals.map { it.meal })
        assertEquals(listOf("Breakfast", "Lunch", "Shake"), Corrections.removed(old, moved).sorted())
    }

    @Test
    fun correctingOneExerciseKeepsTheOthers() {
        fun workout(vararg e: Pair<String, Int>) =
            WorkoutDraftDto("2026-12-21", "Pull", exercises = e.map { (n, reps) -> WorkoutExerciseDto(n, sets = listOf(WorkoutSetDto(1, "7th tile", reps))) })
        val old = workout("Lat pulldown" to 12, "Hammer curl" to 5)
        val fixed = Corrections.merge(old, workout("hammer curl" to 8))
        assertEquals(listOf(12, 8), fixed.exercises.map { it.sets.single().reps })
        // "Also did face pulls" adds; a full new version replaces, and the card names what goes.
        val more = workout("Face pull" to 15)
        assertEquals(listOf("Lat pulldown", "Hammer curl", "Face pull"), Corrections.merge(old, more).exercises.map { it.name })
        val full = workout("Hammer curl" to 8, "Face pull" to 15).copy(replacesLast = true)
        assertEquals(listOf("Lat pulldown"), Corrections.removed(old, Corrections.merge(old, full)))
    }

    // ---------------------------------------------------------------- workouts

    @Test
    fun weightsAreKeptAsWritten() {
        assertEquals(0.0 to "7th tile", WorkoutMath.storedWeight("7th tile"))
        assertEquals(7.5 to "", WorkoutMath.storedWeight("7.5kg"))
        assertEquals(40.0 to "", WorkoutMath.storedWeight("40"))
        assertEquals(5.0 to "5 kg plate per side", WorkoutMath.storedWeight("5 kg plate per side"))
        assertEquals(0.0 to "", WorkoutMath.storedWeight(""))
        assertEquals("7th tile × 12", WorkoutMath.setText(set("Lat pulldown", "7th tile", 12)))
        assertEquals("20 kg × 9 (left)", WorkoutMath.setText(set("Row", "20kg", 9, side = "L")))
        assertEquals("5 kg × 6 (drop)", WorkoutMath.setText(set("Curl", "5 kg", 6, drop = true)))
        assertEquals(listOf("1st tile", "2nd tile", "3rd tile", "4th tile", "11th tile"), listOf(1, 2, 3, 4, 11).map(WorkoutMath::levelText))
    }

    @Test
    fun sidesAndDropSetsAreOneSet() {
        val sets = listOf(
            set("Row", "20 kg", 12, 1, side = "R"), set("Row", "20 kg", 9, 1, side = "L"),
            set("Row", "20 kg", 10, 2), set("Row", "15 kg", 6, 2, drop = true),
            set("Row", "20 kg", 8, 3, side = "L")
        )
        assertEquals(3, WorkoutMath.countSets(sets))
    }

    @Test
    fun tilesAndKgAreNeverCompared() {
        val before = listOf(set("Pulldown", "7th tile", 10, id = 1))
        assertTrue(WorkoutMath.isPersonalRecord(set("Pulldown", "7th tile", 11, id = 2), before))
        assertTrue(WorkoutMath.isPersonalRecord(set("Pulldown", "8th tile", 6, id = 2), before))
        assertFalse(WorkoutMath.isPersonalRecord(set("Pulldown", "6th tile", 15, id = 2), before))
        assertFalse(WorkoutMath.isPersonalRecord(set("Pulldown", "40 kg", 10, id = 2), before))
        val best = WorkoutMath.personalBests(before + set("Pulldown", "8th tile", 6, session = 2)).single()
        assertEquals("8th tile × 6", best.heaviestText)
        assertEquals(0.0, best.bestEstimatedOneRepMaxKg, 0.0)
    }

    @Test
    fun goHeavierOnlyWhenEverySetReachedTheTop() {
        fun workout(session: Long, weight: String, vararg reps: Int) = reps.mapIndexed { i, r -> set("X", weight, r, i + 1, session) }
        fun next(vararg w: List<WorkoutSetEntity>, sets: Int = 3) = WorkoutMath.nextStep("X", sets, "6–10", w.toList())
        assertEquals("7th tile → 8th tile", next(workout(1, "7th tile", 12, 11, 10))!!.text)
        assertEquals("7.5 → 10 kg", next(workout(1, "7.5 kg", 10, 10, 10))!!.text)
        assertNull(next(workout(1, "7th tile", 12, 11, 9)))
        assertNull(next(workout(1, "7th tile", 12, 11)))
        assertEquals(NextStepKind.STUCK, next(workout(3, "20", 8, 7, 7), workout(2, "20", 8, 8, 7), workout(1, "20", 8, 8, 7))!!.kind)
        assertNull(next(workout(3, "20", 9, 8, 7), workout(2, "20", 8, 8, 7), workout(1, "20", 8, 8, 7)))
        assertNull(WorkoutMath.nextStep("Dead hang", 2, "max time", listOf(workout(1, "", 40, 40))))
    }

    @Test
    fun setsPerMuscleCountOnlyThisWeek() {
        val exercises = listOf(
            WorkoutExerciseEntity(1, 1, "Lat pulldown", 3, "6–10", 90, 0, muscles = "lats"),
            WorkoutExerciseEntity(2, 1, "Hammer curl", 2, "10–15", 90, 1, muscles = "biceps, forearms")
        )
        val sessions = listOf(
            WorkoutSessionEntity(1, 1, "Pull", "2026-12-21", 1, 1), // Monday of this week
            WorkoutSessionEntity(2, 1, "Pull", "2026-12-20", 0, 0) // Sunday before
        )
        val sets = listOf(
            set("Lat pulldown", "7th tile", 12, 1), set("lat pulldown ", "7th tile", 11, 2), set("Hammer curl", "7.5", 12, 1),
            set("Lat pulldown", "7th tile", 12, 1, session = 2), set("Something else", "10", 10, 1)
        )
        assertEquals(mapOf("lats" to 2, "biceps" to 1, "forearms" to 1), CoachRepository.weekMuscleSets(today, sessions, sets, exercises))
    }

    @Test
    fun repRanges() {
        assertEquals(6..10, WorkoutMath.repRange("6–10"))
        assertEquals(8..8, WorkoutMath.repRange("8"))
        assertNotNull(WorkoutMath.repRange("12-20"))
        assertNull(WorkoutMath.repRange("max time"))
    }
}
