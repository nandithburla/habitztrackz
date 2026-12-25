package com.habitztrackz.app

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.habitztrackz.app.data.coach.CoachPlan
import com.habitztrackz.app.data.coach.NutritionPlan
import com.habitztrackz.app.data.coach.PlanHabit
import com.habitztrackz.app.data.coach.PlateSizes
import com.habitztrackz.app.data.remote.FoodItemDto
import com.habitztrackz.app.data.remote.MealEntryDto
import com.habitztrackz.app.data.remote.NutritionDraftDto
import com.habitztrackz.app.data.remote.WorkoutDraftDto
import com.habitztrackz.app.data.remote.WorkoutExerciseDto
import com.habitztrackz.app.data.remote.WorkoutSetDto
import com.habitztrackz.app.feature.coach.CoachItem
import com.habitztrackz.app.feature.coach.CoachPhoto
import com.habitztrackz.app.feature.coach.DraftCard
import com.habitztrackz.app.feature.coach.DraftState
import com.habitztrackz.app.feature.coach.PhotoThumbnail
import com.habitztrackz.app.feature.coach.PlanDialog
import com.habitztrackz.app.feature.surplus.PlateCard
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What the user checks before anything is saved. */
@RunWith(AndroidJUnit4::class)
class CoachDraftTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(item: CoachItem, onSave: (Boolean) -> Unit) = compose.setContent {
        MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { DraftCard(item, onSave = onSave, onDiscard = {}) } }
    }

    @Test
    fun mealShowsItsTotalAndSaves() {
        var saved: Boolean? = null
        val lunch = MealEntryDto(
            "2026-12-21", "LUNCH",
            listOf(FoodItemDto("Rice", "250 g", 325.0, 6.8, estimated = false), FoodItemDto("Dal", "1 bowl", 120.0, 6.0))
        )
        show(CoachItem(1, false, "", nutrition = NutritionDraftDto(meals = listOf(lunch), photoCheck = "The rice looks like less."), state = DraftState.OPEN)) { saved = it }
        compose.onNodeWithText("445").assertIsDisplayed()
        compose.onNodeWithText("Dal · 1 bowl *").assertIsDisplayed()
        compose.onNodeWithText("Photo: The rice looks like less.").assertIsDisplayed()
        compose.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals(false, saved)
    }

    @Test
    fun repeatedWorkoutAsksBeforeReplacing() {
        var replace: Boolean? = null
        val curl = WorkoutExerciseDto("Hammer curl", sets = listOf(WorkoutSetDto(1, "7.5kg", 5), WorkoutSetDto(1, "5kg", 6, drop = true)))
        show(CoachItem(1, false, "", workout = WorkoutDraftDto("2026-12-21", "Pull", exercises = listOf(curl)), existingSessionId = 9, state = DraftState.OPEN)) { replace = it }
        compose.onNodeWithText("Set 1   7.5 kg × 5 + 5 kg × 6 (drop)").assertIsDisplayed()
        compose.onNodeWithText("Replace").performScrollTo().performClick()
        assertEquals(true, replace)
    }

    @Test
    fun mealSavedBeforeCanBeAddedToOrReplaced() {
        var replace: Boolean? = null
        val lunch = MealEntryDto("2026-12-21", "LUNCH", listOf(FoodItemDto("Roti", "3", 300.0, 9.0)))
        show(CoachItem(2, false, "", nutrition = NutritionDraftDto(meals = listOf(lunch)), mayReplaceItemId = 1, state = DraftState.OPEN)) { replace = it }
        compose.onNodeWithText("Add").performScrollTo().performClick()
        assertEquals(false, replace)
        compose.onNodeWithText("Replace").performScrollTo().performClick()
        assertEquals(true, replace)
    }

    @Test
    fun savedDraftCannotBeSavedAgain() {
        show(CoachItem(1, false, "", nutrition = NutritionDraftDto(), state = DraftState.SAVED, result = listOf("Today: 1,450 / 2,700 kcal"))) {}
        compose.onNodeWithText("Today: 1,450 / 2,700 kcal").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("Save").fetchSemanticsNodes().size)
    }

    @Test
    fun photoOpensFullScreenAndCloses() {
        val jpeg = java.io.ByteArrayOutputStream().also {
            Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it)
        }.toByteArray()
        compose.setContent { MaterialTheme { PhotoThumbnail(CoachPhoto(jpeg), Modifier.size(72.dp)) } }
        compose.onNodeWithContentDescription("Meal photo").performClick()
        compose.onNodeWithContentDescription("Meal photo, full screen").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close photo").performClick()
        compose.onNodeWithContentDescription("Meal photo, full screen").assertDoesNotExist()
        compose.onNodeWithContentDescription("Meal photo").assertIsDisplayed()
    }

    @Test
    fun plateSizesCanBeChanged() {
        var saved: PlateSizes? = null
        compose.setContent { MaterialTheme { PlateCard(PlateSizes()) { saved = it } } }
        compose.onNodeWithText("Small rectangle").performTextReplacement("320")
        compose.onNodeWithText("Save plate").performClick()
        assertEquals(PlateSizes(150, 320, 650), saved)
    }

    @Test
    fun planPartsCanBeChosen() {
        var chosen: Triple<Boolean, Boolean, Boolean>? = null
        val plan = CoachPlan(nutrition = NutritionPlan(calories = 2700, proteinG = 100), habits = listOf(PlanHabit("gym", "Gym")))
        compose.setContent { MaterialTheme { PlanDialog(plan, onApply = { a, b, c -> chosen = Triple(a, b, c) }, onDismiss = {}) } }
        compose.onNodeWithText("Food targets").assertIsDisplayed()
        compose.onNodeWithText("1 habit").assertIsDisplayed()
        compose.onNodeWithText("Use plan").performClick()
        assertEquals(Triple(true, false, true), chosen)
    }
}
