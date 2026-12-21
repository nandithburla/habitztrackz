package com.habitztrackz.app.feature.surplus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.core.apps.ToolReminderScheduler
import com.habitztrackz.app.core.apps.ToolSettings
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.tools.BodyWeightEntity
import com.habitztrackz.app.data.local.tools.FoodLogEntity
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
    private val settings: ToolSettings,
    private val scheduler: ToolReminderScheduler
) : ViewModel() {
    private val dao = db.surplusDao()
    val today: LocalDate = LocalDate.now()

    val profile: StateFlow<SurplusProfileEntity?> =
        dao.observeProfile().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val todayFood: StateFlow<List<FoodLogEntity>> =
        dao.observeFood(today.toString()).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val weights: StateFlow<List<BodyWeightEntity>> =
        dao.observeWeights().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val reminder: StateFlow<WeighInReminder> = settings.changes()
        .map { WeighInReminder(settings.weighInOn, settings.weighInMinutes) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WeighInReminder(settings.weighInOn, settings.weighInMinutes))

    fun saveProfile(profile: SurplusProfileEntity) = viewModelScope.launch {
        dao.upsertProfile(profile.copy(id = 1, updatedAtEpochMs = System.currentTimeMillis()))
    }

    fun addFood(name: String, calories: Int, proteinG: Int) = viewModelScope.launch {
        if (calories <= 0 && proteinG <= 0) return@launch
        dao.insertFood(
            FoodLogEntity(
                dateIso = today.toString(),
                name = name.trim(),
                calories = calories.coerceIn(0, 10_000),
                proteinG = proteinG.coerceIn(0, 1_000),
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    fun deleteFood(id: Long) = viewModelScope.launch { dao.deleteFood(id) }

    /** Saves today's weight; the plan follows the newest weigh-in, so targets stay right as you gain. */
    fun logWeight(kg: Double) = viewModelScope.launch {
        if (kg !in 20.0..400.0) return@launch
        dao.upsertWeight(BodyWeightEntity(today.toString(), kg, System.currentTimeMillis()))
        dao.getProfile()?.let { dao.upsertProfile(it.copy(weightKg = kg, updatedAtEpochMs = System.currentTimeMillis())) }
    }

    fun deleteWeight(dateIso: String) = viewModelScope.launch { dao.deleteWeight(dateIso) }

    fun setReminder(on: Boolean, minutes: Int) {
        settings.weighInOn = on
        settings.weighInMinutes = minutes
        scheduler.scheduleWeighIn()
    }
}
