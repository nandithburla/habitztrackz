package com.habitztrackz.app

import com.habitztrackz.app.data.local.tools.BodyWeightEntity
import com.habitztrackz.app.data.local.tools.SurplusProfileEntity
import com.habitztrackz.app.data.local.tools.WorkoutSetEntity
import com.habitztrackz.app.feature.surplus.SurplusGoal
import com.habitztrackz.app.feature.surplus.SurplusMath
import com.habitztrackz.app.feature.workout.WorkoutMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ToolsMathTest {

    @Test
    fun leanBulkPlanForAYoungMan() {
        // Mifflin-St Jeor: 10*65 + 6.25*175 - 5*22 + 5 = 1638.75; ×1.55 = 2540; +250 = 2790.
        val plan = SurplusMath.plan(
            SurplusProfileEntity(sex = "MALE", age = 22, heightCm = 175.0, weightKg = 65.0, activity = "MODERATE", goal = "LEAN_BULK", proteinPerKg = 2.0)
        )
        assertEquals(1639, plan.bmr)
        assertEquals(2540, plan.maintenance)
        assertEquals(250, plan.surplus)
        assertEquals(2790, plan.target)
        assertEquals(130, plan.proteinG)
        assertEquals(78, plan.fatG) // 25 % of 2790 kcal / 9
        // Carbs fill the rest: (2790 - 130*4 - 78*9) / 4
        assertEquals(392, plan.carbsG)
        assertEquals(0.227, plan.weeklyGainKg, 0.001)
    }

    @Test
    fun womenUseTheLowerConstantAndCustomSurplusIsUsed() {
        val plan = SurplusMath.plan(
            SurplusProfileEntity(sex = "FEMALE", age = 30, heightCm = 165.0, weightKg = 55.0, activity = "SEDENTARY", goal = "CUSTOM", customSurplus = 150)
        )
        // 10*55 + 6.25*165 - 5*30 - 161 = 1270.25; ×1.2 = 1524.3
        assertEquals(1270, plan.bmr)
        assertEquals(1524, plan.maintenance)
        assertEquals(1674, plan.target)
    }

    @Test
    fun trendSuggestsMoreFoodWhenWeightIsFlat() {
        val today = LocalDate.of(2026, 12, 21)
        val weights = (0..13).map { BodyWeightEntity(today.minusDays(it.toLong()).toString(), 65.0) }
        val trend = SurplusMath.trend(weights, SurplusGoal.LEAN_BULK, today)
        assertEquals(0.0, trend.weeklyChangeKg!!, 0.0001)
        assertTrue(trend.advice.contains("Add about 150 kcal"))
    }

    @Test
    fun trendIsOnTrackForAHealthyGain() {
        val today = LocalDate.of(2026, 12, 21)
        val weights = (0..6).map { BodyWeightEntity(today.minusDays(it.toLong()).toString(), 65.3) } +
            (7..13).map { BodyWeightEntity(today.minusDays(it.toLong()).toString(), 65.0) }
        val trend = SurplusMath.trend(weights, SurplusGoal.LEAN_BULK, today)
        assertEquals(0.3, trend.weeklyChangeKg!!, 0.0001)
        assertTrue(trend.advice.startsWith("On track"))
    }

    @Test
    fun ppluLSplitHasFiveDaysOnSeparateWeekdays() {
        val split = WorkoutMath.PPLUL
        assertEquals(listOf("Push", "Pull", "Legs", "Upper", "Lower"), split.map { it.name })
        val weekdays = split.flatMap { it.weekdays }
        assertEquals(weekdays.size, weekdays.toSet().size)
        assertTrue(split.all { it.exercises.isNotEmpty() })
    }

    private fun set(id: Long, kg: Double, reps: Int, name: String = "Bench press") =
        WorkoutSetEntity(id = id, sessionId = 1, exerciseName = name, setNumber = 1, weightKg = kg, reps = reps, createdAtEpochMs = id)

    @Test
    fun personalRecordsNeedSomethingToBeat() {
        assertFalse("first set ever is not a record", WorkoutMath.isPersonalRecord(set(1, 60.0, 8), emptyList()))
        val earlier = listOf(set(1, 60.0, 8), set(2, 62.5, 5))
        assertTrue("heavier weight", WorkoutMath.isPersonalRecord(set(3, 65.0, 3), earlier))
        assertTrue("more reps at the same weight", WorkoutMath.isPersonalRecord(set(3, 60.0, 10), earlier))
        assertFalse("same as before", WorkoutMath.isPersonalRecord(set(3, 60.0, 8), earlier))
        assertFalse("other exercise does not count", WorkoutMath.isPersonalRecord(set(3, 100.0, 1), listOf(set(1, 20.0, 5, "Curl"))))
    }

    @Test
    fun personalBestsAreGroupedPerExerciseIgnoringCase() {
        val sets = listOf(set(1, 60.0, 8), set(2, 70.0, 2, "bench press"), set(3, 20.0, 12, "Curl"))
        val bests = WorkoutMath.personalBests(sets)
        assertEquals(2, bests.size)
        val bench = bests.first { it.exercise.equals("Bench press", ignoreCase = true) }
        assertEquals(70.0, bench.heaviestKg, 0.0)
        assertEquals(2, bench.totalSets)
        // 60 × 8 → 60 * (1 + 8/30) = 76 beats 70 × 2 → 74.67
        assertEquals(76.0, bench.bestEstimatedOneRepMaxKg, 0.01)
    }

    @Test
    fun formatsWeights() {
        assertEquals("60", WorkoutMath.formatKg(60.0))
        assertEquals("62.5", WorkoutMath.formatKg(62.5))
        assertEquals("12 reps", WorkoutMath.setText(0.0, 12))
        assertEquals(setOf(1, 3), WorkoutMath.weekdaysOf("3,1,9,x"))
    }
}
