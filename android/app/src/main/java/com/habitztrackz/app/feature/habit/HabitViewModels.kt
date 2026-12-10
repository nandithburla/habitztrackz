package com.habitztrackz.app.feature.habit

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.alarm.NotificationHelper
import com.habitztrackz.app.alarm.ReminderAlarmScheduler
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.engine.AnalyticsEngine
import com.habitztrackz.app.domain.engine.ScheduleEngine
import com.habitztrackz.app.domain.engine.StreakEngine
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitAnalytics
import com.habitztrackz.app.domain.model.HabitPriority
import com.habitztrackz.app.domain.model.HabitRecord
import com.habitztrackz.app.domain.model.HabitReminder
import com.habitztrackz.app.domain.model.HabitScheduleVersion
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import com.habitztrackz.app.domain.model.ScheduleType
import com.habitztrackz.app.domain.model.SkipBehavior
import com.habitztrackz.app.domain.model.StreakResult
import com.habitztrackz.app.widget.WidgetRefreshHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject

data class HabitEditorState(
    val habitId: Long = 0L,
    val isEditing: Boolean = false,
    val name: String = "",
    val description: String = "",
    val type: HabitType = HabitType.YES_NO,
    val category: String = "Health",
    val groupName: String = "",
    val iconName: String = "check_circle",
    val colorHex: Long = 0xFF0F766E,
    val customImagePath: String? = null,
    val targetValueText: String = "1",
    val unit: String = "",
    val priority: HabitPriority = HabitPriority.MEDIUM,
    val startDate: LocalDate = LocalDate.now(),
    val effectiveFromDate: LocalDate = LocalDate.now(),
    val scheduleType: ScheduleType = ScheduleType.DAILY,
    val selectedWeekdays: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val weeklyTargetCount: Int = 3,
    val intervalDays: Int = 2,
    val specificDates: Set<LocalDate> = setOf(LocalDate.now()),
    val skipBehavior: SkipBehavior = SkipBehavior.PRESERVE_STREAK,
    val autoComplete: Boolean = true,
    val retainAboveTarget: Boolean = true,
    val isPaused: Boolean = false,
    val reminders: List<HabitReminder> = emptyList(),
    val validationError: String? = null
)

@HiltViewModel
class CreateEditHabitViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    savedStateHandle: SavedStateHandle,
    private val habitRepository: HabitRepository,
    private val reminderScheduler: ReminderAlarmScheduler
) : ViewModel() {

    private val editingHabitId: Long = savedStateHandle.get<Long>("habitId") ?: 0L
    private val _state = MutableStateFlow(HabitEditorState(habitId = editingHabitId, isEditing = editingHabitId > 0L))
    val state: StateFlow<HabitEditorState> = _state.asStateFlow()

    init {
        if (editingHabitId > 0L) {
            viewModelScope.launch {
                val habit = habitRepository.getHabitById(editingHabitId) ?: return@launch
                val versions = habitRepository.getScheduleVersionsForHabit(editingHabitId)
                val latestVersion = versions.lastOrNull()
                val reminders = habitRepository.getRemindersForHabit(editingHabitId)
                _state.value = HabitEditorState(
                    habitId = habit.id,
                    isEditing = true,
                    name = habit.name,
                    description = habit.description,
                    type = habit.type,
                    category = habit.category,
                    groupName = habit.groupName,
                    iconName = habit.iconName,
                    colorHex = habit.colorHex,
                    customImagePath = habit.customImagePath,
                    targetValueText = if (habit.targetValue % 1.0 == 0.0) habit.targetValue.toInt().toString() else habit.targetValue.toString(),
                    unit = habit.unit,
                    priority = habit.priority,
                    startDate = habit.startDate,
                    effectiveFromDate = LocalDate.now(),
                    scheduleType = latestVersion?.scheduleType ?: ScheduleType.DAILY,
                    selectedWeekdays = latestVersion?.selectedWeekdays()?.ifEmpty { DayOfWeek.entries.toSet() } ?: DayOfWeek.entries.toSet(),
                    weeklyTargetCount = latestVersion?.weeklyTargetCount ?: 3,
                    intervalDays = latestVersion?.intervalDays ?: 2,
                    specificDates = latestVersion?.specificDates?.ifEmpty { setOf(LocalDate.now()) } ?: setOf(LocalDate.now()),
                    skipBehavior = habit.skipBehavior,
                    autoComplete = habit.autoComplete,
                    retainAboveTarget = habit.retainAboveTarget,
                    isPaused = habit.isPaused,
                    reminders = reminders
                )
            }
        }
    }

    fun update(transform: (HabitEditorState) -> HabitEditorState) {
        _state.value = transform(_state.value).copy(validationError = null)
    }

    fun addReminder(hour: Int, minute: Int, alarmStyle: Boolean = false) {
        val current = _state.value
        val newRem = HabitReminder(
            id = 0,
            habitId = current.habitId,
            hour = hour.coerceIn(0, 23),
            minute = minute.coerceIn(0, 59),
            isAlarmStyle = alarmStyle
        )
        _state.value = current.copy(reminders = current.reminders + newRem)
    }

    fun updateReminder(index: Int, updated: HabitReminder) {
        val list = _state.value.reminders.toMutableList()
        if (index in list.indices) {
            list[index] = updated
            _state.value = _state.value.copy(reminders = list)
        }
    }

    fun removeReminder(index: Int) {
        val list = _state.value.reminders.toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            _state.value = _state.value.copy(reminders = list)
        }
    }

    fun saveHabit(onSaved: (Long) -> Unit) {
        val s = _state.value
        if (s.name.isBlank()) {
            _state.value = s.copy(validationError = "Please enter a habit name.")
            return
        }
        val target = when (s.type) {
            HabitType.YES_NO, HabitType.QUIT_AVOID -> 1.0
            HabitType.NUMERICAL, HabitType.DURATION, HabitType.LIMIT -> {
                val parsed = s.targetValueText.toDoubleOrNull()
                if (parsed == null || parsed <= 0.0) {
                    _state.value = s.copy(validationError = "Enter a positive numeric target.")
                    return
                }
                parsed
            }
        }
        if (s.scheduleType == ScheduleType.WEEKDAYS && s.selectedWeekdays.isEmpty()) {
            _state.value = s.copy(validationError = "Select at least one weekday.")
            return
        }
        if (s.scheduleType == ScheduleType.SPECIFIC_DATES && s.specificDates.isEmpty()) {
            _state.value = s.copy(validationError = "Add at least one specific date.")
            return
        }

        viewModelScope.launch {
            val habit = Habit(
                id = s.habitId,
                name = s.name.trim(),
                description = s.description.trim(),
                type = s.type,
                category = s.category.trim().ifBlank { "Health" },
                groupName = s.groupName.trim(),
                iconName = s.iconName,
                colorHex = s.colorHex,
                customImagePath = s.customImagePath,
                targetValue = target,
                unit = when (s.type) {
                    HabitType.DURATION -> s.unit.ifBlank { "min" }
                    else -> s.unit.trim()
                },
                priority = s.priority,
                startDate = s.startDate,
                isPaused = s.isPaused,
                pausedFromDate = if (s.isPaused) LocalDate.now() else null,
                skipBehavior = s.skipBehavior,
                autoComplete = s.autoComplete,
                retainAboveTarget = s.retainAboveTarget
            )
            val version = HabitScheduleVersion(
                habitId = s.habitId,
                effectiveFromDate = if (s.isEditing) s.effectiveFromDate else s.startDate,
                scheduleType = s.scheduleType,
                weekdaysMask = HabitScheduleVersion.maskFromWeekdays(s.selectedWeekdays),
                weeklyTargetCount = s.weeklyTargetCount.coerceIn(1, 7),
                intervalDays = s.intervalDays.coerceAtLeast(1),
                specificDates = s.specificDates,
                targetValueSnapshot = target
            )
            val savedId = habitRepository.saveHabitWithScheduleAndReminders(
                habit = habit,
                scheduleVersion = version,
                reminders = s.reminders,
                effectiveFromDate = s.effectiveFromDate
            )
            reminderScheduler.scheduleRemindersForHabit(savedId)
            habitRepository.evaluateChallengesAndAchievements(LocalDate.now())
            WidgetRefreshHelper.refreshAll(appContext)
            onSaved(savedId)
        }
    }
}

data class HabitDetailUiState(
    val habit: Habit? = null,
    val todayDate: LocalDate = LocalDate.now(),
    val activeSchedule: HabitScheduleVersion? = null,
    val todayRecord: HabitRecord? = null,
    val todayStatus: HabitStatus = HabitStatus.PENDING,
    val isScheduledToday: Boolean = true,
    val streak: StreakResult = StreakResult(0, 0, false, ""),
    val analytics: HabitAnalytics? = null,
    val reminders: List<HabitReminder> = emptyList(),
    val records: List<HabitRecord> = emptyList(),
    val use24Hour: Boolean = false
)

@HiltViewModel
class HabitDetailViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    savedStateHandle: SavedStateHandle,
    private val habitRepository: HabitRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val reminderScheduler: ReminderAlarmScheduler,
    private val notificationHelper: NotificationHelper
) : ViewModel() {

    val habitId: Long = savedStateHandle.get<Long>("habitId") ?: 0L

    val uiState: StateFlow<HabitDetailUiState> = combine(
        habitRepository.observeHabitById(habitId),
        habitRepository.observeScheduleVersionsForHabit(habitId),
        habitRepository.observeRecordsForHabit(habitId),
        habitRepository.observeRemindersForHabit(habitId),
        preferencesRepository.preferencesFlow
    ) { habit, versions, records, reminders, prefs ->
        if (habit == null) return@combine HabitDetailUiState()
        val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
        val activeSchedule = ScheduleEngine.resolveScheduleForDate(versions, today, habit.startDate, habit.targetValue)
        val todayRec = records.firstOrNull { it.date == today }
        val status = ScheduleEngine.evaluateStatus(habit, versions, todayRec, today, today)
        val scheduled = ScheduleEngine.isScheduledOn(habit, versions, today)
        val streak = StreakEngine.calculateStreak(habit, versions, records, today, prefs.firstDayOfWeek)
        val analytics = AnalyticsEngine.computeHabitAnalytics(habit, versions, records, today, prefs.firstDayOfWeek)

        HabitDetailUiState(
            habit = habit,
            todayDate = today,
            activeSchedule = activeSchedule,
            todayRecord = todayRec,
            todayStatus = status,
            isScheduledToday = scheduled,
            streak = streak,
            analytics = analytics,
            reminders = reminders,
            records = records,
            use24Hour = prefs.use24HourFormat
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HabitDetailUiState())

    fun logProgress(date: LocalDate, value: Double, explicitComplete: Boolean = false) {
        viewModelScope.launch {
            val updated = habitRepository.updateHabitProgress(habitId, date, value, explicitComplete)
            if (updated?.status == HabitStatus.COMPLETED && date == uiState.value.todayDate) {
                reminderScheduler.onHabitCompletedToday(habitId)
                val unlocked = habitRepository.evaluateChallengesAndAchievements(date)
                unlocked.forEach { notificationHelper.showAchievementUnlocked(it) }
            }
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    fun incrementToday(delta: Double) {
        viewModelScope.launch {
            val today = uiState.value.todayDate
            val updated = habitRepository.incrementHabitProgress(habitId, today, delta)
            if (updated?.status == HabitStatus.COMPLETED) {
                reminderScheduler.onHabitCompletedToday(habitId)
                val unlocked = habitRepository.evaluateChallengesAndAchievements(today)
                unlocked.forEach { notificationHelper.showAchievementUnlocked(it) }
            }
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    fun markSkipped(date: LocalDate, reason: String = "") {
        viewModelScope.launch {
            habitRepository.markHabitSkipped(habitId, date, reason)
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    fun saveTodayNote(note: String) {
        viewModelScope.launch {
            habitRepository.updateRecordNote(habitId, uiState.value.todayDate, note.trim())
        }
    }

    fun togglePaused() {
        val h = uiState.value.habit ?: return
        viewModelScope.launch {
            habitRepository.setHabitPaused(habitId, !h.isPaused, uiState.value.todayDate)
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    fun deleteHabit(onDeleted: () -> Unit) {
        val h = uiState.value.habit ?: return
        viewModelScope.launch {
            uiState.value.reminders.forEach { reminderScheduler.cancelReminder(habitId, it.id) }
            habitRepository.deleteHabit(h)
            WidgetRefreshHelper.refreshAll(appContext)
            onDeleted()
        }
    }
}
