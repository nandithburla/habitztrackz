package com.habitztrackz.app.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.components.SectionHeader
import com.habitztrackz.app.core.components.StatusPill
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.core.theme.HabitzTheme
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.engine.AnalyticsEngine
import com.habitztrackz.app.domain.engine.ScheduleEngine
import com.habitztrackz.app.domain.model.DaySummary
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

enum class CalendarViewMode(val label: String) {
    WEEK("Week"),
    MONTH("Month"),
    YEAR_HEATMAP("Year Heatmap")
}

data class CalendarDayHabitRow(
    val habit: Habit,
    val status: HabitStatus
)

data class CalendarUiState(
    val today: LocalDate = LocalDate.now(),
    val selectedDate: LocalDate = LocalDate.now(),
    val visibleMonth: YearMonth = YearMonth.now(),
    val daySummaries: Map<LocalDate, DaySummary> = emptyMap(),
    val selectedDaySummary: DaySummary? = null,
    val selectedDayHabits: List<CalendarDayHabitRow> = emptyList(),
    val firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY
)

@HiltViewModel
class CalendarViewModel @Inject constructor(
    habitRepository: HabitRepository,
    preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val selectedDate = MutableStateFlow(LocalDate.now())
    private val visibleMonth = MutableStateFlow(YearMonth.now())

    private val rawData = combine(
        habitRepository.observeActiveHabits(),
        habitRepository.observeAllScheduleVersions(),
        habitRepository.observeAllRecords(),
        habitRepository.observeJournalEntries(),
        preferencesRepository.preferencesFlow
    ) { habits, versions, records, journals, prefs ->
        CalendarDataBundle(habits, versions, records, journals.map { it.date }.toSet(), prefs)
    }

    val uiState: StateFlow<CalendarUiState> = combine(
        rawData,
        selectedDate,
        visibleMonth
    ) { bundle, selDate, month ->
        val today = HabitDayClock.currentHabitDate(bundle.prefs.dayStartHour, bundle.prefs.dayStartMinute)
        val versionsByHabit = bundle.versions.groupBy { it.habitId }
        val recordsByHabit = bundle.records.groupBy { it.habitId }

        // Precompute rolling 365 days + visible month
        val start = minOf(today.minusDays(364), month.atDay(1))
        val end = maxOf(today, month.atEndOfMonth())
        val summaries = mutableMapOf<LocalDate, DaySummary>()
        var cursor = start
        while (!cursor.isAfter(end)) {
            summaries[cursor] = AnalyticsEngine.computeDaySummary(
                date = cursor,
                habits = bundle.habits,
                versionsByHabit = versionsByHabit,
                recordsByHabit = recordsByHabit,
                journalDates = bundle.journalDates,
                today = today
            )
            cursor = cursor.plusDays(1)
        }

        val selectedSummary = summaries[selDate] ?: AnalyticsEngine.computeDaySummary(
            date = selDate,
            habits = bundle.habits,
            versionsByHabit = versionsByHabit,
            recordsByHabit = recordsByHabit,
            journalDates = bundle.journalDates,
            today = today
        )

        val selectedRows = bundle.habits.mapNotNull { habit ->
            val vers = versionsByHabit[habit.id].orEmpty()
            if (!ScheduleEngine.isScheduledOn(habit, vers, selDate)) return@mapNotNull null
            val rec = recordsByHabit[habit.id].orEmpty().firstOrNull { it.date == selDate }
            val status = ScheduleEngine.evaluateStatus(habit, vers, rec, selDate, today)
            CalendarDayHabitRow(habit, status)
        }

        CalendarUiState(
            today = today,
            selectedDate = selDate,
            visibleMonth = month,
            daySummaries = summaries,
            selectedDaySummary = selectedSummary,
            selectedDayHabits = selectedRows,
            firstDayOfWeek = bundle.prefs.firstDayOfWeek
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CalendarUiState())

    fun selectDate(date: LocalDate) {
        selectedDate.value = date
        visibleMonth.value = YearMonth.from(date)
    }

    fun shiftMonth(deltaMonths: Long) {
        visibleMonth.value = visibleMonth.value.plusMonths(deltaMonths)
    }

    private data class CalendarDataBundle(
        val habits: List<Habit>,
        val versions: List<com.habitztrackz.app.domain.model.HabitScheduleVersion>,
        val records: List<com.habitztrackz.app.domain.model.HabitRecord>,
        val journalDates: Set<LocalDate>,
        val prefs: com.habitztrackz.app.data.datastore.UserPreferences
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    onOpenHabitDetail: (Long) -> Unit,
    onOpenJournalForDate: (LocalDate) -> Unit,
    viewModel: CalendarViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var mode by remember { mutableStateOf(CalendarViewMode.MONTH) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Calendar & Heatmaps") }) }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "mode_selector") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalendarViewMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.label) }
                        )
                    }
                }
            }

            item(key = "calendar_card") {
                HabitzCard {
                    when (mode) {
                        CalendarViewMode.WEEK -> WeekCalendarStrip(state, viewModel::selectDate)
                        CalendarViewMode.MONTH -> MonthCalendarGrid(
                            state = state,
                            onSelectDate = viewModel::selectDate,
                            onPrevMonth = { viewModel.shiftMonth(-1) },
                            onNextMonth = { viewModel.shiftMonth(1) }
                        )
                        CalendarViewMode.YEAR_HEATMAP -> YearlyHeatmapSection(state, viewModel::selectDate)
                    }
                }
            }

            // Daily Summary Card (shown first when tapping any date)
            state.selectedDaySummary?.let { summary ->
                item(key = "daily_summary") {
                    HabitzCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    HabitDayClock.formatDate(summary.date, "EEEE, MMM d, yyyy"),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    "${summary.completedCount}/${summary.scheduledCount} completed (${(summary.completionRate * 100).toInt()}%)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(onClick = { onOpenJournalForDate(summary.date) }) {
                                Icon(Icons.Rounded.Book, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (summary.hasJournal) "Open Journal" else "Write Journal")
                            }
                        }
                    }
                }
            }

            item(key = "day_habits_header") {
                SectionHeader(
                    title = "Habits on ${HabitDayClock.formatDate(state.selectedDate, "MMM d")}",
                    subtitle = "Tap any habit to inspect or update its record"
                )
            }

            if (state.selectedDayHabits.isEmpty()) {
                item(key = "no_habits_day") {
                    HabitzCard {
                        Text(
                            "No habits were scheduled on this date.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(state.selectedDayHabits, key = { "day_habit_${it.habit.id}" }) { row ->
                    HabitzCard(onClick = { onOpenHabitDetail(row.habit.id) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(row.habit.name, style = MaterialTheme.typography.titleSmall)
                                Text(row.habit.category, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(status = row.status)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekCalendarStrip(state: CalendarUiState, onSelect: (LocalDate) -> Unit) {
    val weekStart = HabitDayClock.startOfWeek(state.selectedDate, state.firstDayOfWeek)
    val days = (0..6).map { weekStart.plusDays(it.toLong()) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Week of ${HabitDayClock.formatDate(weekStart, "MMM d")}",
            style = MaterialTheme.typography.titleSmall
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            days.forEach { day ->
                val summary = state.daySummaries[day]
                val isSelected = day == state.selectedDate
                val bg = heatmapColorFor(summary?.completionRate ?: 0f, (summary?.scheduledCount ?: 0) > 0)
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .clickable { onSelect(day) }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(bg)
                            .border(
                                width = if (isSelected) 2.dp else 0.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${day.dayOfMonth}", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthCalendarGrid(
    state: CalendarUiState,
    onSelectDate: (LocalDate) -> Unit,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit
) {
    val month = state.visibleMonth
    val firstDay = month.atDay(1)
    val daysInMonth = month.lengthOfMonth()
    val startOffset = (firstDay.dayOfWeek.value - state.firstDayOfWeek.value + 7) % 7
    val totalCells = ((startOffset + daysInMonth + 6) / 7) * 7

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPrevMonth) { Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous month") }
            Text(
                "${month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${month.year}",
                style = MaterialTheme.typography.titleMedium
            )
            IconButton(onClick = onNextMonth) { Icon(Icons.Rounded.ChevronRight, contentDescription = "Next month") }
        }

        // Weekday headers
        Row(modifier = Modifier.fillMaxWidth()) {
            (0..6).forEach { idx ->
                val dow = DayOfWeek.of(((state.firstDayOfWeek.value - 1 + idx) % 7) + 1)
                Text(
                    text = dow.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val rows = totalCells / 7
        for (r in 0 until rows) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in 0 until 7) {
                    val cellIdx = r * 7 + c
                    val dayNum = cellIdx - startOffset + 1
                    if (dayNum in 1..daysInMonth) {
                        val date = month.atDay(dayNum)
                        val summary = state.daySummaries[date]
                        val isSelected = date == state.selectedDate
                        val cellColor = heatmapColorFor(summary?.completionRate ?: 0f, (summary?.scheduledCount ?: 0) > 0)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(cellColor)
                                .border(
                                    width = if (isSelected) 2.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { onSelectDate(date) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$dayNum",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (date == state.today) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun YearlyHeatmapSection(state: CalendarUiState, onSelect: (LocalDate) -> Unit) {
    val end = state.today
    val start = end.minusDays(363)
    val weeks = (0 until 52).map { w ->
        (0 until 7).map { d -> start.plusDays((w * 7 + d).toLong()) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("52-Week Consistency Heatmap", style = MaterialTheme.typography.titleMedium)
        Text(
            "Tap any cell to inspect that day's summary and journal entry.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            weeks.forEach { weekDays ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    weekDays.forEach { day ->
                        val summary = state.daySummaries[day]
                        val color = heatmapColorFor(summary?.completionRate ?: 0f, (summary?.scheduledCount ?: 0) > 0)
                        val isSelected = day == state.selectedDate
                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(color)
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = RoundedCornerShape(3.dp)
                                )
                                .clickable { onSelect(day) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun heatmapColorFor(rate: Float, hasScheduled: Boolean): Color {
    val sem = HabitzTheme.semantic
    if (!hasScheduled || rate <= 0f) return sem.heatmapEmpty
    return when {
        rate >= 0.99f -> sem.heatmapFull
        rate >= 0.70f -> sem.heatmapHigh
        rate >= 0.35f -> sem.heatmapMid
        else -> sem.heatmapLow
    }
}
