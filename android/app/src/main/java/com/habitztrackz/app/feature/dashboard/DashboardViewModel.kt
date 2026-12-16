package com.habitztrackz.app.feature.dashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.alarm.NotificationHelper
import com.habitztrackz.app.alarm.ReminderAlarmScheduler
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.core.update.ApkUpdateManager
import com.habitztrackz.app.core.update.ReleaseInfo
import com.habitztrackz.app.core.update.UpdateCheckResult
import com.habitztrackz.app.data.datastore.UserPreferences
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.engine.ScheduleEngine
import com.habitztrackz.app.domain.engine.StreakEngine
import com.habitztrackz.app.domain.model.HabitRecord
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import com.habitztrackz.app.domain.model.HabitWithTodayState
import com.habitztrackz.app.widget.WidgetRefreshHelper
import com.habitztrackz.app.domain.engine.AnalyticsEngine
import com.habitztrackz.app.domain.model.DaySummary
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DashboardUiState(
    val isLoading: Boolean = true,
    val profileName: String = "",
    val todayDate: LocalDate = LocalDate.now(),
    val preferences: UserPreferences = UserPreferences(),
    val todayHabits: List<HabitWithTodayState> = emptyList(),
    val categories: List<String> = emptyList(),
    val selectedCategory: String? = null,
    val searchQuery: String = "",
    val completedCount: Int = 0,
    val totalScheduledCount: Int = 0,
    val bestActiveStreak: Int = 0,
    val availableUpdate: ReleaseInfo? = null,
    val snackbarMessage: String? = null,
    val lastUndoHabitId: Long? = null,
    val lastUndoPreviousRecord: HabitRecord? = null,
    /** This week, first day first: drives the week strip at the top of Today. */
    val weekDays: List<DaySummary> = emptyList()
) {
    val completionFraction: Float
        get() = if (totalScheduledCount == 0) 0f else (completedCount.toFloat() / totalScheduledCount.toFloat()).coerceIn(0f, 1f)
}

/** What the user was trying to do when we found the habit paused; done right after they resume it. */
sealed interface AfterResume {
    data object Nothing : AfterResume
    data object Complete : AfterResume
    data class Increment(val delta: Double) : AfterResume
    data object Skip : AfterResume
    data object OpenManualEntry : AfterResume
    data object OpenTimer : AfterResume
}

data class PausedPrompt(val item: HabitWithTodayState, val then: AfterResume)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val habitRepository: HabitRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val reminderScheduler: ReminderAlarmScheduler,
    private val notificationHelper: NotificationHelper,
    private val apkUpdateManager: ApkUpdateManager
) : ViewModel() {

    private val selectedCategory = MutableStateFlow<String?>(null)
    private val searchQuery = MutableStateFlow("")
    // Startup update checks run once at the app root (AppUpdateViewModel); the dashboard only shows a banner.
    private val availableUpdate = apkUpdateManager.lastResult.map { (it as? UpdateCheckResult.Available)?.release }
    private val snackbarState = MutableStateFlow<Triple<String?, Long?, HabitRecord?>>(Triple(null, null, null))

    private val coreDataFlow = combine(
        habitRepository.observeProfile(),
        habitRepository.observeActiveHabits(),
        habitRepository.observeAllScheduleVersions(),
        habitRepository.observeAllRecords(),
        habitRepository.observeAllReminders()
    ) { profile, habits, versions, records, reminders ->
        CoreBundle(profile?.displayName.orEmpty(), habits, versions, records, reminders)
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        coreDataFlow,
        preferencesRepository.preferencesFlow,
        selectedCategory,
        searchQuery,
        combine(availableUpdate, snackbarState) { upd, sb -> upd to sb }
    ) { bundle, prefs, catFilter, query, (upd, sb) ->
        val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
        val versionsByHabit = bundle.versions.groupBy { it.habitId }
        val recordsByHabit = bundle.records.groupBy { it.habitId }
        val remindersByHabit = bundle.reminders.groupBy { it.habitId }

        val states = bundle.habits.map { habit ->
            val versions = versionsByHabit[habit.id].orEmpty()
            val records = recordsByHabit[habit.id].orEmpty()
            val todayRec = records.firstOrNull { it.date == today }
            val activeSchedule = ScheduleEngine.resolveScheduleForDate(versions, today, habit.startDate, habit.targetValue)
            val isScheduledToday = ScheduleEngine.isScheduledOn(habit, versions, today)
            val status = ScheduleEngine.evaluateStatus(habit, versions, todayRec, today, today)
            val streak = StreakEngine.calculateStreak(habit, versions, records, today, prefs.firstDayOfWeek)
            HabitWithTodayState(
                habit = habit,
                activeSchedule = activeSchedule,
                todayRecord = todayRec,
                effectiveStatus = status,
                isScheduledToday = isScheduledToday,
                streak = streak,
                reminders = remindersByHabit[habit.id].orEmpty()
            )
        }

        val scheduledItems = states.filter { it.isScheduledToday || it.todayRecord != null }
        val filtered = scheduledItems.filter { item ->
            val matchesCat = catFilter == null || item.habit.category.equals(catFilter, ignoreCase = true)
            val matchesSearch = query.isBlank() ||
                item.habit.name.contains(query, ignoreCase = true) ||
                item.habit.groupName.contains(query, ignoreCase = true) ||
                item.habit.category.contains(query, ignoreCase = true)
            matchesCat && matchesSearch
        }

        val weekStart = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(prefs.firstDayOfWeek))
        val weekDays = (0L until 7L).map { offset ->
            AnalyticsEngine.computeDaySummary(
                date = weekStart.plusDays(offset),
                habits = bundle.habits,
                versionsByHabit = versionsByHabit,
                recordsByHabit = recordsByHabit,
                journalDates = emptySet(),
                today = today
            )
        }

        val eligibleForRing = states.filter { it.isScheduledToday && it.effectiveStatus != HabitStatus.PAUSED }
        val completedCount = eligibleForRing.count { it.effectiveStatus == HabitStatus.COMPLETED }

        DashboardUiState(
            isLoading = false,
            profileName = bundle.profileName,
            todayDate = today,
            preferences = prefs,
            todayHabits = filtered,
            categories = bundle.habits.map { it.category }.distinct().sorted(),
            selectedCategory = catFilter,
            searchQuery = query,
            completedCount = completedCount,
            totalScheduledCount = eligibleForRing.size,
            bestActiveStreak = states.maxOfOrNull { it.streak.currentStreak } ?: 0,
            availableUpdate = upd,
            snackbarMessage = sb.first,
            lastUndoHabitId = sb.second,
            lastUndoPreviousRecord = sb.third,
            weekDays = weekDays
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardUiState())


    fun setCategoryFilter(category: String?) {
        selectedCategory.value = category
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    private val _pausedPrompt = MutableStateFlow<PausedPrompt?>(null)
    /** Set when the user tries to track a paused habit: the screen asks them to resume it first. */
    val pausedPrompt: StateFlow<PausedPrompt?> = _pausedPrompt

    /** True (and asks to resume) when [item] is paused, so the caller must not track it. */
    fun askToResumeIfPaused(item: HabitWithTodayState, then: AfterResume): Boolean {
        if (item.effectiveStatus != HabitStatus.PAUSED) return false
        _pausedPrompt.value = PausedPrompt(item, then)
        return true
    }

    fun dismissPausedPrompt() {
        _pausedPrompt.value = null
    }

    /** Resumes the habit from the prompt and then does what the user wanted. Returns the follow-up for the screen. */
    fun resumeFromPrompt(): PausedPrompt? {
        val prompt = _pausedPrompt.value ?: return null
        _pausedPrompt.value = null
        val item = prompt.item
        viewModelScope.launch {
            habitRepository.setHabitPaused(item.habit.id, false, uiState.value.todayDate)
            val active = item.copy(effectiveStatus = HabitStatus.PENDING)
            when (val then = prompt.then) {
                AfterResume.Complete ->
                    if (item.todayRecord?.status == HabitStatus.COMPLETED) resumedMessage(item) else toggleComplete(active)
                is AfterResume.Increment -> incrementProgress(active, then.delta)
                AfterResume.Skip -> skipHabitToday(active)
                else -> resumedMessage(item)
            }
            WidgetRefreshHelper.refreshAll(appContext)
        }
        return prompt
    }

    private fun resumedMessage(item: HabitWithTodayState) {
        snackbarState.value = Triple("Resumed \"${item.habit.name}\"", null, null)
    }

    fun toggleComplete(item: HabitWithTodayState) {
        if (askToResumeIfPaused(item, AfterResume.Complete)) return
        viewModelScope.launch {
            val today = uiState.value.todayDate
            val prev = item.todayRecord
            if (item.effectiveStatus == HabitStatus.COMPLETED) {
                habitRepository.resetRecordForDate(item.habit.id, today)
                snackbarState.value = Triple("Marked \"${item.habit.name}\" pending", item.habit.id, prev)
            } else {
                val updated = habitRepository.updateHabitProgress(
                    habitId = item.habit.id,
                    date = today,
                    newProgressValue = item.activeSchedule.targetValueSnapshot,
                    explicitComplete = true
                )
                if (updated?.status == HabitStatus.COMPLETED) {
                    reminderScheduler.onHabitCompletedToday(item.habit.id)
                }
                evaluateAndNotify(today)
                snackbarState.value = Triple("Completed \"${item.habit.name}\"", item.habit.id, prev)
            }
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    fun incrementProgress(item: HabitWithTodayState, delta: Double) {
        if (askToResumeIfPaused(item, AfterResume.Increment(delta))) return
        viewModelScope.launch {
            val today = uiState.value.todayDate
            val prev = item.todayRecord
            val updated = habitRepository.incrementHabitProgress(item.habit.id, today, delta)
            if (updated?.status == HabitStatus.COMPLETED) {
                reminderScheduler.onHabitCompletedToday(item.habit.id)
                evaluateAndNotify(today)
                snackbarState.value = Triple("Target reached for \"${item.habit.name}\"!", item.habit.id, prev)
            } else if (item.habit.type == HabitType.LIMIT && updated?.status == HabitStatus.MISSED) {
                snackbarState.value = Triple("Limit exceeded for \"${item.habit.name}\"", item.habit.id, prev)
            }
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    fun setManualProgress(item: HabitWithTodayState, value: Double) {
        viewModelScope.launch {
            val today = uiState.value.todayDate
            val prev = item.todayRecord
            val updated = habitRepository.updateHabitProgress(item.habit.id, today, value, explicitComplete = false)
            if (updated?.status == HabitStatus.COMPLETED) {
                reminderScheduler.onHabitCompletedToday(item.habit.id)
                evaluateAndNotify(today)
            }
            snackbarState.value = Triple("Updated \"${item.habit.name}\"", item.habit.id, prev)
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    fun skipHabitToday(item: HabitWithTodayState) {
        if (askToResumeIfPaused(item, AfterResume.Skip)) return
        viewModelScope.launch {
            val today = uiState.value.todayDate
            val prev = item.todayRecord
            habitRepository.markHabitSkipped(item.habit.id, today)
            snackbarState.value = Triple("Skipped \"${item.habit.name}\" for today", item.habit.id, prev)
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    /** Pauses or resumes several habits at once (from selection mode or the long-press menu). */
    fun setPaused(items: List<HabitWithTodayState>, paused: Boolean) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val today = uiState.value.todayDate
            items.forEach { habitRepository.setHabitPaused(it.habit.id, paused, today) }
            val what = if (items.size == 1) "\"${items[0].habit.name}\"" else "${items.size} habits"
            snackbarState.value = Triple("${if (paused) "Paused" else "Resumed"} $what", null, null)
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    /** Deletes habits with their history and cancels their reminders. */
    fun delete(items: List<HabitWithTodayState>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            items.forEach { item ->
                item.reminders.forEach { reminderScheduler.cancelReminder(item.habit.id, it.id) }
                habitRepository.deleteHabit(item.habit)
            }
            val what = if (items.size == 1) "\"${items[0].habit.name}\"" else "${items.size} habits"
            snackbarState.value = Triple("Deleted $what", null, null)
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    fun undoLastAction() {
        val (_, habitId, prev) = snackbarState.value
        if (habitId == null) return
        viewModelScope.launch {
            val today = uiState.value.todayDate
            if (prev == null) {
                habitRepository.resetRecordForDate(habitId, today)
            } else {
                habitRepository.updateHabitProgress(
                    habitId = habitId,
                    date = today,
                    newProgressValue = prev.progressValue,
                    explicitComplete = prev.status == HabitStatus.COMPLETED
                )
            }
            snackbarState.value = Triple(null, null, null)
            WidgetRefreshHelper.refreshAll(appContext)
        }
    }

    fun clearSnackbar() {
        snackbarState.value = Triple(null, null, null)
    }

    private suspend fun evaluateAndNotify(today: LocalDate) {
        val newlyUnlocked = habitRepository.evaluateChallengesAndAchievements(today)
        newlyUnlocked.forEach { notificationHelper.showAchievementUnlocked(it) }
    }

    private data class CoreBundle(
        val profileName: String,
        val habits: List<com.habitztrackz.app.domain.model.Habit>,
        val versions: List<com.habitztrackz.app.domain.model.HabitScheduleVersion>,
        val records: List<HabitRecord>,
        val reminders: List<com.habitztrackz.app.domain.model.HabitReminder>
    )
}
