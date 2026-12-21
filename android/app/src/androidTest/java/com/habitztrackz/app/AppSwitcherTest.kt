package com.habitztrackz.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.habitztrackz.app.core.apps.AppSpace
import com.habitztrackz.app.core.apps.AppSwitcherBar
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The bar at the top: shows the open app and switches to the others. */
@RunWith(AndroidJUnit4::class)
class AppSwitcherTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun switchesBetweenTheThreeApps() {
        var current by mutableStateOf(AppSpace.HABITS)
        compose.setContent { MaterialTheme { AppSwitcherBar(current = current, onSwitch = { current = it }) } }

        compose.onNodeWithText("Habit tracker").assertIsDisplayed()

        compose.onNodeWithContentDescription("Switch app. Current app: Habit tracker").performClick()
        compose.onNodeWithText("Surplus calculator").assertIsDisplayed()
        compose.onNodeWithText("Workout tracker").performClick()
        compose.waitForIdle()
        assertEquals(AppSpace.WORKOUT, current)
        compose.onNodeWithText("Workout tracker").assertIsDisplayed()

        compose.onNodeWithContentDescription("Switch app. Current app: Workout tracker").performClick()
        compose.onNodeWithText("Surplus calculator").performClick()
        compose.waitForIdle()
        assertEquals(AppSpace.SURPLUS, current)
    }
}
