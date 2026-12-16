package com.habitztrackz.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.habitztrackz.app.alarm.NotificationHelper
import com.habitztrackz.app.alarm.ReminderAlarmScheduler
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.remote.AssistantActionDto
import com.habitztrackz.app.data.remote.AssistantReminderDto
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import com.habitztrackz.app.domain.model.ScheduleType
import com.habitztrackz.app.feature.assistant.ActionOutcome
import com.habitztrackz.app.feature.assistant.AssistantActionExecutor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek

/** The assistant's actions save exactly what the habit editor would. */
@RunWith(AndroidJUnit4::class)
class AssistantActionsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: HabitzDatabase
    private lateinit var habits: HabitRepository
    private lateinit var scheduler: ReminderAlarmScheduler
    private lateinit var executor: AssistantActionExecutor

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, HabitzDatabase::class.java).allowMainThreadQueries().build()
        val prefs = UserPreferencesRepository(context)
        habits = HabitRepository(db, prefs)
        scheduler = ReminderAlarmScheduler(context, habits, NotificationHelper(context))
        executor = AssistantActionExecutor(context, habits, scheduler, prefs)
    }

    @After
    fun tearDown() = runBlocking {
        habits.getAllReminders().forEach { scheduler.cancelReminder(it.habitId, it.id) }
        db.close()
    }

    private fun create(
        name: String,
        reminders: List<AssistantReminderDto> = emptyList(),
        habitType: String = "YES_NO",
        target: Double? = null,
        unit: String? = null,
        schedule: String = "DAILY",
        weekdays: List<Int> = emptyList()
    ) = AssistantActionDto(
        type = "create_habit", name = name, reminders = reminders, habitType = habitType,
        target = target, unit = unit, schedule = schedule, weekdays = weekdays
    )

    @Test
    fun createsHabitWithReminderAndDefaults() = runBlocking {
        val outcome = executor.execute(create("Protein Intake", listOf(AssistantReminderDto(21, 0))), emptyList())

        assertTrue(outcome is ActionOutcome.HabitCreated)
        val id = (outcome as ActionOutcome.HabitCreated).habitId
        val habit = habits.getHabitById(id)!!
        assertEquals("Protein Intake", habit.name)
        assertEquals(HabitType.YES_NO, habit.type)
        assertEquals("fitness", habit.iconName)
        val reminders = habits.getRemindersForHabit(id)
        assertEquals(listOf(21 to 0), reminders.map { it.hour to it.minute })
        assertTrue(reminders.single().isEnabled)
        assertEquals(ScheduleType.DAILY, habits.getScheduleVersionsForHabit(id).single().scheduleType)
    }

    @Test
    fun createsMeasurableHabitOnWeekdays() = runBlocking {
        val action = create(
            "Drink Water",
            reminders = listOf(AssistantReminderDto(8, 0, alarm = true)),
            habitType = "NUMERICAL", target = 8.0, unit = "glasses",
            schedule = "WEEKDAYS", weekdays = listOf(1, 3, 5)
        )
        val id = (executor.execute(action, emptyList()) as ActionOutcome.HabitCreated).habitId

        val habit = habits.getHabitById(id)!!
        assertEquals(HabitType.NUMERICAL, habit.type)
        assertEquals(8.0, habit.targetValue, 0.0)
        assertEquals("glasses", habit.unit)
        assertEquals("water", habit.iconName)
        val version = habits.getScheduleVersionsForHabit(id).single()
        assertEquals(ScheduleType.WEEKDAYS, version.scheduleType)
        assertEquals(
            listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
            DayOfWeek.entries.filter { version.isWeekdaySelected(it) }
        )
        assertTrue(habits.getRemindersForHabit(id).single().isAlarmStyle)
    }

    @Test
    fun refusesDuplicateHabitName() = runBlocking {
        executor.execute(create("Read"), emptyList())
        val existing = habits.observeActiveHabits().first()
        val outcome = executor.execute(create("read"), existing)
        assertTrue(outcome is ActionOutcome.Failed)
        assertEquals(1, habits.observeActiveHabits().first().size)
    }

    @Test
    fun addsRemindersWithoutDuplicates() = runBlocking {
        val id = (executor.execute(create("Walk", listOf(AssistantReminderDto(7, 0))), emptyList()) as ActionOutcome.HabitCreated).habitId
        val list = habits.observeActiveHabits().first()

        val add = AssistantActionDto(type = "add_reminder", habitId = id, reminders = listOf(AssistantReminderDto(7, 0), AssistantReminderDto(18, 30)))
        val outcome = executor.execute(add, list)
        assertTrue(outcome is ActionOutcome.RemindersAdded)
        assertEquals(listOf(7 to 0, 18 to 30), habits.getRemindersForHabit(id).map { it.hour to it.minute }.sortedBy { it.first })

        val again = AssistantActionDto(type = "add_reminder", habitId = id, reminders = listOf(AssistantReminderDto(18, 30)))
        assertTrue(executor.execute(again, list) is ActionOutcome.Failed)
    }

    @Test
    fun marksHabitDoneToday() = runBlocking {
        val id = (executor.execute(create("Stretch"), emptyList()) as ActionOutcome.HabitCreated).habitId
        val list = habits.observeActiveHabits().first()

        val outcome = executor.execute(AssistantActionDto(type = "complete_habit", habitId = id), list)
        assertTrue(outcome is ActionOutcome.Completed)
        val prefs = UserPreferencesRepository(context).getSnapshot()
        val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
        val record = habits.observeRecordsForHabit(id).first().single { it.date == today }
        assertEquals(HabitStatus.COMPLETED, record.status)
    }

    @Test
    fun unknownActionsAndHabitsAreRefused() = runBlocking {
        assertTrue(executor.execute(AssistantActionDto(type = "delete_everything"), emptyList()) is ActionOutcome.Failed)
        assertTrue(executor.execute(AssistantActionDto(type = "complete_habit", habitId = 999), emptyList()) is ActionOutcome.Failed)
        assertTrue(executor.execute(create("  "), emptyList()) is ActionOutcome.Failed)
    }

    @Test
    fun completingPausedHabitResumesItAndCountsAsDone() = runBlocking {
        val created = executor.execute(create("Reading"), emptyList()) as ActionOutcome.HabitCreated
        val prefs = UserPreferencesRepository(context).getSnapshot()
        val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
        habits.setHabitPaused(created.habitId, true, today)
        val paused = habits.getHabitById(created.habitId)!!
        assertTrue(paused.isPaused)

        val outcome = executor.execute(AssistantActionDto(type = "complete_habit", habitId = created.habitId), listOf(paused))

        assertTrue(outcome is ActionOutcome.Completed && outcome.resumed)
        val habit = habits.getHabitById(created.habitId)!!
        assertTrue("habit is resumed", !habit.isPaused)
        val record = habits.observeRecordsForHabit(created.habitId).first().single { it.date == today }
        assertEquals(HabitStatus.COMPLETED, record.status)
        val versions = habits.getScheduleVersionsForHabit(created.habitId)
        assertEquals(
            "Today shows it as completed, not paused",
            HabitStatus.COMPLETED,
            com.habitztrackz.app.domain.engine.ScheduleEngine.evaluateStatus(habit, versions, record, today, today)
        )
    }
}
