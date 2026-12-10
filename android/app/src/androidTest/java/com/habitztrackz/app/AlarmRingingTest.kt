package com.habitztrackz.app

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.habitztrackz.app.alarm.AlarmActivity
import com.habitztrackz.app.alarm.AlarmRingingService
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitReminder
import com.habitztrackz.app.domain.model.HabitScheduleVersion
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.widget.WidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** The full-screen alarm: it rings with the chosen label and wallpaper, and Done/Dismiss stop it. */
@RunWith(AndroidJUnit4::class)
class AlarmRingingTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<HabitzTrackzApp>()
    private val ep get() = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java)
    private var createdHabitId = 0L

    @Before
    fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
    }

    @After
    fun cleanUp() = runBlocking {
        AlarmRingingService.act(app, AlarmRingingService.ACTION_DISMISS)
        if (createdHabitId > 0) ep.habitRepository().getHabitById(createdHabitId)?.let { ep.habitRepository().deleteHabit(it) }
    }

    private fun waitUntil(what: String, timeoutMs: Long = 10_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for: $what")
            Thread.sleep(100)
        }
    }

    @Test
    fun testAlarmShowsLabelAndDismissStopsIt() {
        val reminder = HabitReminder(
            habitId = 0, hour = 7, minute = 0, isAlarmStyle = true,
            label = "Drink water now", wallpaper = "builtin:ocean", soundUri = "builtin:chime"
        )
        val scenario = ActivityScenario.launch(AlarmActivity::class.java)
        scenario.onActivity { assertTrue(AlarmRingingService.preview(it, reminder, "Drink Water")) }
        waitUntil("alarm to ring") { AlarmRingingService.current.value != null }
        assertTrue(AlarmRingingService.current.value!!.isPreview)

        compose.onNodeWithText("Drink water now").assertIsDisplayed()
        compose.onNodeWithText("Drink Water").assertIsDisplayed()
        compose.onNodeWithText("Dismiss").performClick()
        waitUntil("alarm to stop") { AlarmRingingService.current.value == null }
        scenario.close()
    }

    @Test
    fun realAlarmRingsAndDoneCompletesTheHabit() = runBlocking {
        val repo = ep.habitRepository()
        createdHabitId = repo.saveHabitWithScheduleAndReminders(
            habit = Habit(name = "Alarm test habit"),
            scheduleVersion = HabitScheduleVersion(habitId = 0, effectiveFromDate = LocalDate.now().minusDays(1)),
            reminders = listOf(HabitReminder(habitId = 0, hour = 6, minute = 30, isAlarmStyle = true, label = "Wake up and stretch"))
        )
        val reminderId = repo.getRemindersForHabit(createdHabitId).single().id

        val scenario = ActivityScenario.launch(AlarmActivity::class.java)
        scenario.onActivity { assertTrue(AlarmRingingService.ring(it, createdHabitId, reminderId)) }
        waitUntil("alarm to ring") { AlarmRingingService.current.value?.reminderId == reminderId }
        assertEquals("Wake up and stretch", AlarmRingingService.current.value!!.title)

        compose.onNodeWithText("Wake up and stretch").assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        waitUntil("alarm to stop") { AlarmRingingService.current.value == null }

        val prefs = ep.preferencesRepository().getSnapshot()
        val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
        waitUntil("habit to be completed") {
            runBlocking { ep.database().habitRecordDao().getRecord(createdHabitId, today.toString()) }?.status == HabitStatus.COMPLETED.name
        }
        scenario.close()
    }
}
