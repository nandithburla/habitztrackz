package com.habitztrackz.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.habitztrackz.app.alarm.NotificationHelper
import com.habitztrackz.app.alarm.ReminderAlarmScheduler
import com.habitztrackz.app.core.apps.ToolSettings
import com.habitztrackz.app.data.coach.CoachPlan
import com.habitztrackz.app.data.coach.CoachRepository
import com.habitztrackz.app.data.coach.HabitKeys
import com.habitztrackz.app.data.coach.HabitSync
import com.habitztrackz.app.data.coach.MealType
import com.habitztrackz.app.data.coach.NutritionPlan
import com.habitztrackz.app.data.coach.PlanDay
import com.habitztrackz.app.data.coach.PlanExercise
import com.habitztrackz.app.data.coach.PlanHabit
import com.habitztrackz.app.data.coach.PlanProfile
import com.habitztrackz.app.data.coach.ShakeItem
import com.habitztrackz.app.data.coach.ShakePlan
import com.habitztrackz.app.data.coach.WorkoutPlan
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.remote.FoodItemDto
import com.habitztrackz.app.data.remote.MealEntryDto
import com.habitztrackz.app.data.remote.NutritionDraftDto
import com.habitztrackz.app.data.remote.WorkoutDraftDto
import com.habitztrackz.app.data.remote.WorkoutExerciseDto
import com.habitztrackz.app.data.remote.WorkoutSetDto
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.model.HabitStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Importing a plan, saving checked drafts, and ticking the linked habits, on a real database. */
@RunWith(AndroidJUnit4::class)
class CoachRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today: LocalDate = LocalDate.now()
    private lateinit var db: HabitzDatabase
    private lateinit var habits: HabitRepository
    private lateinit var coach: CoachRepository
    private lateinit var settings: ToolSettings
    private var seededBefore = false

    private val plan = CoachPlan(
        format = CoachPlan.FORMAT,
        nutrition = NutritionPlan(
            profile = PlanProfile(weightKg = 70.0), calories = 2700, proteinG = 100, fatG = 70, carbsG = 417,
            shake = ShakePlan(items = listOf(ShakeItem("Milk", calories = 600.0, proteinG = 40.0), ShakeItem("Oats", calories = 400.0, proteinG = 25.0)))
        ),
        workout = WorkoutPlan(
            days = listOf(PlanDay("Pull", listOf(1), listOf(PlanExercise("Lat pulldown", listOf("Lats"), 3, "6–10", 120, "7th tile")))),
            weeklySets = mapOf("lats" to 15)
        ),
        habits = listOf(
            PlanHabit(HabitKeys.SHAKE, "Shake"), PlanHabit(HabitKeys.CREATINE, "Creatine"), PlanHabit(HabitKeys.PROTEIN, "Protein goal"),
            PlanHabit(HabitKeys.WEIGH_IN, "Weigh in", schedule = "WEEKLY", timesPerWeek = 3), PlanHabit(HabitKeys.GYM, "Gym")
        )
    )

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, HabitzDatabase::class.java).allowMainThreadQueries().build()
        val prefs = UserPreferencesRepository(context)
        habits = HabitRepository(db, prefs)
        settings = ToolSettings(context)
        seededBefore = settings.splitSeeded
        val sync = HabitSync(context, db, habits, ReminderAlarmScheduler(context, habits, NotificationHelper(context)), prefs)
        coach = CoachRepository(db, Json { ignoreUnknownKeys = true; encodeDefaults = true }, settings, sync)
    }

    @After
    fun tearDown() {
        settings.splitSeeded = seededBefore
        db.close()
    }

    private suspend fun isDone(name: String): Boolean {
        val habit = habits.observeActiveHabits().first().single { it.name == name }
        return db.habitRecordDao().getRecord(habit.id, today.toString())?.status == HabitStatus.COMPLETED.name
    }

    @Test
    fun importingTwiceDoesNotDuplicateAnything() = runBlocking {
        coach.applyPlan(plan, targets = true, split = true, habits = true)
        coach.applyPlan(plan, targets = true, split = true, habits = true)
        assertEquals(5, habits.observeActiveHabits().first().size)
        assertEquals(listOf("Pull"), db.workoutDao().getDays().map { it.name })
        assertEquals("7th tile", db.workoutDao().getAllExercises().single().startWeight)
        assertTrue(coach.getPlan()!!.habits.all { it.habitId != null })
        assertEquals(70.0, db.surplusDao().getProfile()!!.weightKg, 0.0)
    }

    @Test
    fun onlyChosenPartsAreApplied() = runBlocking {
        coach.applyPlan(plan, targets = true, split = false, habits = false)
        assertEquals(2700, coach.getPlan()!!.nutrition!!.calories)
        assertNull(coach.getPlan()!!.workout)
        assertTrue(db.workoutDao().getDays().isEmpty())
        assertTrue(habits.observeActiveHabits().first().isEmpty())
        coach.removeTargets()
        assertNull(coach.getPlan()!!.nutrition)
    }

    @Test
    fun shakeCountsOnlyWhenBothHalvesAreLogged() = runBlocking {
        coach.applyPlan(plan, targets = true, split = false, habits = true)
        assertTrue(db.surplusDao().getFood(today.toString()).isEmpty())
        coach.logShake(today, 0.5)
        assertEquals(false, isDone("Shake"))
        assertEquals(true, isDone("Creatine"))
        coach.logShake(today, 0.5)
        assertEquals(true, isDone("Shake"))
        assertEquals(1000, db.surplusDao().getFood(today.toString()).sumOf { it.calories })
        assertEquals(false, isDone("Protein goal"))
    }

    @Test
    fun correctionReplacesOnlyWhatItCorrects() = runBlocking {
        coach.applyPlan(plan, targets = true, split = false, habits = true)
        coach.addFood(today, "Banana", 100, 1, MealType.SNACK)
        fun lunch(roti: Int) = NutritionDraftDto(
            meals = listOf(MealEntryDto(today.toString(), "LUNCH", listOf(FoodItemDto("Roti", "$roti", roti * 100.0, roti * 3.0))))
        )
        val first = coach.saveNutrition(lunch(2), replace = null)
        assertEquals(1, coach.alreadyLogged(lunch(3)).size)
        val second = coach.saveNutrition(lunch(3), replace = first)
        assertEquals(listOf("Banana" to 100, "Roti" to 300), db.surplusDao().getFood(today.toString()).map { it.name to it.calories }.sortedBy { it.first })
        assertTrue(second.lines.first().startsWith("Today: 400 / 2,700 kcal"))
        coach.logWeight(today, 70.4)
        assertEquals(true, isDone("Weigh in"))
    }

    @Test
    fun workoutIsSavedOnItsDayAndCanBeReplaced() = runBlocking {
        coach.applyPlan(plan, targets = false, split = true, habits = true)
        fun pull(vararg reps: Int) = WorkoutDraftDto(
            today.toString(), "pull",
            exercises = listOf(WorkoutExerciseDto("Lat pulldown", sets = reps.mapIndexed { i, r -> WorkoutSetDto(i + 1, "7th tile", r) }))
        )
        assertNull(coach.sameWorkout(pull(12)))
        coach.saveWorkout(pull(12, 11, 9), replaceSessionId = null)
        val existing = coach.sameWorkout(pull(12))
        assertNotNull(existing)
        val saved = coach.saveWorkout(pull(12, 11, 10), existing!!.id)
        val sessions = db.workoutDao().getAllSessions()
        assertEquals("Pull", sessions.single().dayName)
        assertEquals(listOf(12, 11, 10), db.workoutDao().getAllSets().map { it.reps })
        assertEquals(mapOf("lats" to 3), CoachRepository.weekMuscleSets(today, sessions, db.workoutDao().getAllSets(), db.workoutDao().getAllExercises()))
        assertTrue(saved.lines.any { "7th tile → 8th tile" in it })
        assertEquals(true, isDone("Gym"))
    }
}
