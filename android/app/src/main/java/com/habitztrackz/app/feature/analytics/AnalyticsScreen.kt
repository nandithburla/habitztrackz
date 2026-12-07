package com.habitztrackz.app.feature.analytics

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.core.components.CompletionTrendLineChart
import com.habitztrackz.app.core.components.EmptyStateCard
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.components.WeekdayBarChart
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.core.util.CsvExporter
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.engine.AnalyticsEngine
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitRecord
import com.habitztrackz.app.domain.model.OverallAnalytics
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

data class AnalyticsUiState(
    val overall: OverallAnalytics? = null,
    val habits: List<Habit> = emptyList(),
    val records: List<HabitRecord> = emptyList()
)

@HiltViewModel
class AnalyticsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    habitRepository: HabitRepository,
    preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val uiState: StateFlow<AnalyticsUiState> = combine(
        habitRepository.observeActiveHabits(),
        habitRepository.observeAllScheduleVersions(),
        habitRepository.observeAllRecords(),
        preferencesRepository.preferencesFlow
    ) { habits, versions, records, prefs ->
        val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
        val overall = AnalyticsEngine.computeOverallAnalytics(
            habits = habits,
            versionsByHabit = versions.groupBy { it.habitId },
            recordsByHabit = records.groupBy { it.habitId },
            today = today,
            firstDayOfWeek = prefs.firstDayOfWeek
        )
        AnalyticsUiState(overall = overall, habits = habits, records = records)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AnalyticsUiState())

    suspend fun exportCsvToUri(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val s = uiState.value
            val csv = CsvExporter.buildHabitHistoryCsv(s.habits, s.records)
            appContext.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(csv.toByteArray(Charsets.UTF_8))
            } ?: error("Could not write CSV file.")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(
    onOpenAchievements: () -> Unit,
    onOpenHabitDetail: (Long) -> Unit,
    viewModel: AnalyticsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Overall, 1 = Per Habit
    var selectedHabitId by remember { mutableStateOf<Long?>(null) }

    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                viewModel.exportCsvToUri(uri).fold(
                    onSuccess = { snackbarHostState.showSnackbar("CSV report exported successfully.") },
                    onFailure = { snackbarHostState.showSnackbar("CSV export failed: ${it.message}") }
                )
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Insights & Analytics") },
                actions = {
                    IconButton(onClick = onOpenAchievements) {
                        Icon(Icons.Rounded.EmojiEvents, contentDescription = "Achievements")
                    }
                    IconButton(onClick = { csvLauncher.launch("habitztrackz_report_${LocalDate.now()}.csv") }) {
                        Icon(Icons.Rounded.Download, contentDescription = "Export CSV")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { pad ->
        val overall = state.overall
        if (overall == null || state.habits.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
                EmptyStateCard(
                    icon = Icons.Rounded.AutoGraph,
                    title = "No analytics yet",
                    description = "Once you create and log habits, completion rates, streaks, weekday patterns, and CSV reports will appear here."
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "analytics_tabs") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = activeTab == 0, onClick = { activeTab = 0 }, label = { Text("Overall") })
                    FilterChip(selected = activeTab == 1, onClick = { activeTab = 1 }, label = { Text("By Habit") })
                }
            }

            if (activeTab == 0) {
                item(key = "kpi_grid") {
                    HabitzCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            StatBox("Completion Rate", "${(overall.overallCompletionRate * 100).toInt()}%")
                            StatBox("Total Done", "${overall.totalCompletedOccurrences}")
                            StatBox("Best Streak", "${overall.allTimeLongestStreak}")
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Calculated strictly over eligible scheduled occurrences (${overall.totalCompletedOccurrences}/${overall.totalEligibleOccurrences}). Unscheduled days are never counted as failures.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                item(key = "trend_chart") {
                    HabitzCard {
                        Text("30-Day Progress Trend", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(12.dp))
                        CompletionTrendLineChart(points = overall.last30DaysTrend)
                    }
                }

                item(key = "weekday_chart") {
                    HabitzCard {
                        Text("Schedule Performance by Weekday", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(12.dp))
                        WeekdayBarChart(rates = overall.weekdayCompletionRates)
                    }
                }

                items(overall.perHabitSummaries, key = { "summary_${it.habitId}" }) { hStats ->
                    HabitzCard(onClick = { onOpenHabitDetail(hStats.habitId) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(hStats.habitName, style = MaterialTheme.typography.titleSmall)
                            Text("${(hStats.completionRate * 100).toInt()}%", style = MaterialTheme.typography.titleSmall, color = Color(hStats.colorHex))
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { hStats.completionRate },
                            color = Color(hStats.colorHex),
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Streak: ${hStats.currentStreak} (best ${hStats.longestStreak}) · Done ${hStats.completedCount} · Skipped ${hStats.skippedCount} · Missed ${hStats.missedCount}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                val chosen = overall.perHabitSummaries.firstOrNull { it.habitId == selectedHabitId }
                    ?: overall.perHabitSummaries.firstOrNull()

                item(key = "habit_selector") {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        overall.perHabitSummaries.forEach { h ->
                            FilterChip(
                                selected = chosen?.habitId == h.habitId,
                                onClick = { selectedHabitId = h.habitId },
                                label = { Text(h.habitName) }
                            )
                        }
                    }
                }

                if (chosen != null) {
                    item(key = "chosen_habit_kpis") {
                        HabitzCard {
                            Text(chosen.habitName, style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(10.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                StatBox("Rate", "${(chosen.completionRate * 100).toInt()}%")
                                StatBox("Current", "${chosen.currentStreak}")
                                StatBox("Longest", "${chosen.longestStreak}")
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                StatBox("Completed", "${chosen.completedCount}")
                                StatBox("Skipped", "${chosen.skippedCount}")
                                StatBox("Missed", "${chosen.missedCount}")
                            }
                        }
                    }
                    item(key = "chosen_habit_compare") {
                        HabitzCard {
                            Text("Monthly Comparison", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            val diff = ((chosen.currentMonthRate - chosen.previousMonthRate) * 100).toInt()
                            Text(
                                "This month: ${(chosen.currentMonthRate * 100).toInt()}%  ·  Last month: ${(chosen.previousMonthRate * 100).toInt()}% (${if (diff >= 0) "+$diff%" else "$diff%"})",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    item(key = "chosen_habit_weekdays") {
                        HabitzCard {
                            Text("Weekday Adherence", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(12.dp))
                            WeekdayBarChart(rates = chosen.weekdayAdherence)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBox(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
