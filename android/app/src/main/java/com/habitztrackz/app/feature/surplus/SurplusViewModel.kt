package com.habitztrackz.app.feature.surplus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.core.apps.ToolReminderScheduler
import com.habitztrackz.app.core.apps.ToolSettings
import com.habitztrackz.app.data.coach.CoachRepository
import com.habitztrackz.app.data.coach.MealType
import com.habitztrackz.app.data.coach.NutritionPlan
import com.habitztrackz.app.data.coach.PlateSizes
import com.habitztrackz.app.data.coach.WeeklyAdvice
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.tools.BodyWeightEntity
import com.habitztrackz.app.data.local.tools.FoodLogEntity
import com.habitztrackz.app.data.local.tools.SavedFoodEntity
import com.habitztrackz.app.data.local.tools.SurplusProfileEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class WeighInReminder(val on: Boolean, val minutes: Int)

@HiltViewModel
class SurplusViewModel @Inject constructor(
    db: HabitzDatabase,
    private val coach: CoachRepository,
    private val settings: ToolSettings,
    private val scheduler: ToolReminderScheduler
) : ViewModel() {
    private val dao = db.surplusDao()
    val today: LocalDate = LocalDate.now()

    val profile: StateFlow<SurplusProfileEntity?> =
        dao.observeProfile().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    /** The user's own targets, when a plan was imported. */
    val ownPlan: StateFlow<NutritionPlan?> =
        coach.observePlan().map { it?.nutrition }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val todayFood: StateFlow<List<FoodLogEntity>> =
        dao.observeFood(today.toString()).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val savedFoods: StateFlow<List<SavedFoodEntity>> =
        dao.observeSavedFoods().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val weights: StateFlow<List<BodyWeightEntity>> =
        dao.observeWeights().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val reminder: StateFlow<WeighInReminder> = settings.changes()
        .map { WeighInReminder(settings.weighInOn, settings.weighInMinutes) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WeighInReminder(settings.weighInOn, settings.weighInMinutes))
    val foodReminders: StateFlow<Boolean> = settings.changes().map { settings.foodRemindersOn }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), settings.foodRemindersOn)

    fun saveProfile(profile: SurplusProfileEntity) = viewModelScope.launch {
        dao.upsertProfile(profile.copy(id = 1, updatedAtEpochMs = System.currentTimeMillis()))
    }

    fun addFood(name: String, calories: Int, proteinG: Int, meal: MealType?) =
        viewModelScope.launch { coach.addFood(today, name, calories, proteinG, meal) }

    fun logShake(portion: Double) = viewModelScope.launch { coach.logShake(today, portion) }

    fun deleteFood(id: Long) = viewModelScope.launch { dao.deleteFood(id) }

    fun deleteSavedFood(id: Long) = viewModelScope.launch { dao.deleteSavedFood(id) }

    fun logWeight(kg: Double) = viewModelScope.launch { coach.logWeight(today, kg) }

    fun deleteWeight(dateIso: String) = viewModelScope.launch { dao.deleteWeight(dateIso) }

    /** Changes the user's own targets; carbs take up the difference in calories. */
    fun setTargets(calories: Int, proteinG: Int) = viewModelScope.launch {
        if (calories !in 800..8000 || proteinG !in 20..500) return@launch
        coach.updateNutrition { it.withTargets(calories, proteinG) }
    }

    /** How much each part of the user's plate holds; the assistant works out amounts from it. */
    fun setPlate(plate: PlateSizes) = viewModelScope.launch {
        if (plate.isValid) coach.updateNutrition { it.copy(plate = plate) }
    }

    /** The user tapped "Change" on the weekly advice. */
    fun accept(advice: WeeklyAdvice) = viewModelScope.launch {
        val average = com.habitztrackz.app.data.coach.NutritionCoach.weekAverage(weights.value, today, 0)
        coach.updateNutrition { p ->
            p.withTargets(advice.newCalories ?: p.calories, advice.newProteinG ?: p.proteinG).copy(
                adjustedOnIso = if (advice.newCalories != null) today.toString() else p.adjustedOnIso,
                startWeightKg = if (advice.newCalories != null && average != null) average else p.startWeightKg
            )
        }
    }

    fun useCalculated() = viewModelScope.launch { coach.removeTargets() }

    private fun NutritionPlan.withTargets(calories: Int, proteinG: Int) = copy(
        calories = calories, proteinG = proteinG,
        carbsG = if (fatG > 0) ((calories - proteinG * 4 - fatG * 9) / 4).coerceAtLeast(0) else 0
    )

    fun setReminder(on: Boolean, minutes: Int) {
        settings.weighInOn = on
        settings.weighInMinutes = minutes
        scheduler.scheduleWeighIn()
    }

    fun setFoodReminders(on: Boolean) {
        settings.foodRemindersOn = on
        scheduler.scheduleFoodChecks()
    }
}
