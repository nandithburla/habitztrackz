package com.habitztrackz.app

import android.Manifest
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.habitztrackz.app.domain.model.HabitReminder
import com.habitztrackz.app.feature.habit.RemindersCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The habit editor's main "Reminders & Alarm" section: add an alarm with the time picker, then remove it. */
@RunWith(AndroidJUnit4::class)
class RemindersCardTest {

    @get:Rule
    val compose = createComposeRule()

    @Before
    fun allowNotifications() {
        // Otherwise Android 13+ would show its permission dialog over the test.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
    }

    @Test
    fun addAlarmWithTimePickerThenRemoveIt() {
        var reminders by mutableStateOf(emptyList<HabitReminder>())
        compose.setContent {
            MaterialTheme {
                RemindersCard(
                    reminders = reminders,
                    onAdd = { h, m, alarm ->
                        reminders = reminders + HabitReminder(habitId = 0, hour = h, minute = m, isAlarmStyle = alarm)
                    },
                    onUpdate = { idx, rem -> reminders = reminders.toMutableList().also { it[idx] = rem } },
                    onRemove = { idx -> reminders = reminders.toMutableList().also { it.removeAt(idx) } }
                )
            }
        }

        compose.onNodeWithText("Reminders & Alarm").assertIsDisplayed()
        compose.onNodeWithText("No reminders yet.").assertIsDisplayed()

        compose.onNodeWithText("Add alarm").performClick()
        compose.onNodeWithText("Alarm time").assertIsDisplayed()
        compose.onNodeWithText("Set").performClick()

        compose.runOnIdle {
            assertEquals(1, reminders.size)
            assertTrue("A reminder added with \"Add alarm\" rings as an alarm", reminders[0].isAlarmStyle)
            assertEquals(0, reminders[0].minute)
        }
        // The reminder shows as one compact row; tapping it opens the full editor.
        compose.onNodeWithContentDescription("Edit reminder", substring = true).performClick()
        compose.onNodeWithText("Ring as alarm").assertIsDisplayed()
        compose.onNodeWithText("Alarm name").performTextInput("Protein time")
        compose.onNodeWithText("Off").performScrollTo().performClick() // gentle wake-up off
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle {
            assertEquals("Protein time", reminders[0].label)
            assertEquals(0, reminders[0].fadeInSeconds)
        }

        compose.onNodeWithContentDescription("Edit reminder", substring = true).performClick()
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(reminders.isEmpty()) }
        compose.onNodeWithText("No reminders yet.").assertIsDisplayed()
    }
}
