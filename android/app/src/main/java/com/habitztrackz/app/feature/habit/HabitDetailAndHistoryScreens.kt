package com.habitztrackz.app.feature.habit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.habitztrackz.app.core.components.DurationTimerDialog
import com.habitztrackz.app.core.components.EmptyStateCard
import com.habitztrackz.app.core.components.HabitVisualCatalog
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.components.ManualProgressDialog
import com.habitztrackz.app.core.components.StatusPill
import com.habitztrackz.app.core.components.WeekdayBarChart
import com.habitztrackz.app.core.components.formatNumber
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.core.theme.HabitzTheme
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitDetailScreen(
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onOpenHistory: (Long) -> Unit,
    viewModel: HabitDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val habit = state.habit
    var showManualDialog by remember { mutableStateOf(false) }
    var showTimerDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var noteDraft by remember(state.todayRecord?.note) { mutableStateOf(state.todayRecord?.note ?: "") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(habit?.name ?: "Habit Details") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (habit != null) {
                        IconButton(onClick = { onOpenHistory(habit.id) }) {
                            Icon(Icons.Rounded.History, contentDescription = "History")
                        }
                        IconButton(onClick = { onEdit(habit.id) }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit")
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                        }
                    }
                }
            )
        }
    ) { pad ->
        if (habit == null) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Text("Loading habit...")
            }
            return@Scaffold
        }

        val accent = Color(habit.colorHex)
        val curProgress = state.todayRecord?.progressValue ?: 0.0
        val target = state.activeSchedule?.targetValueSnapshot ?: habit.targetValue

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Identity & Today Progress Card
            HabitzCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (habit.customImagePath != null && File(habit.customImagePath).exists()) {
                        AsyncImage(
                            model = File(habit.customImagePath),
                            contentDescription = habit.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(HabitVisualCatalog.iconFor(habit.iconName), contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(habit.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${habit.category} · ${habit.type.displayName} · ${habit.priority.label}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(status = state.todayStatus)
                }

                if (habit.description.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(habit.description, style = MaterialTheme.typography.bodyMedium)
                }

                Spacer(Modifier.height(14.dp))
                if (habit.type != HabitType.YES_NO && habit.type != HabitType.QUIT_AVOID) {
                    val ratio = if (target <= 0.0) 0f else (curProgress / target).toFloat().coerceIn(0f, 1f)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Today's Progress", style = MaterialTheme.typography.labelLarge)
                        Text("${formatNumber(curProgress)} / ${formatNumber(target)} ${habit.unit}".trim(), style = MaterialTheme.typography.labelLarge, color = accent)
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { ratio },
                        color = accent,
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                    )
                    Spacer(Modifier.height(12.dp))
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.logProgress(state.todayDate, target, explicitComplete = true) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (state.todayStatus == HabitStatus.COMPLETED) "Completed" else "Complete")
                    }
                    OutlinedButton(onClick = { viewModel.markSkipped(state.todayDate) }) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Skip")
                    }
                }

                if (habit.type == HabitType.NUMERICAL || habit.type == HabitType.DURATION || habit.type == HabitType.LIMIT) {
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { viewModel.incrementToday(-1.0) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Remove, contentDescription = null)
                            Text("1")
                        }
                        FilledTonalButton(onClick = { viewModel.incrementToday(1.0) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Text("1")
                        }
                        if (habit.type == HabitType.DURATION) {
                            FilledTonalButton(onClick = { showTimerDialog = true }, modifier = Modifier.weight(1.3f)) {
                                Icon(Icons.Rounded.Timer, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Timer")
                            }
                        } else {
                            FilledTonalButton(onClick = { showManualDialog = true }, modifier = Modifier.weight(1.3f)) {
                                Text("Manual")
                            }
                        }
                    }
                }
            }

            // Streak Card
            HabitzCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Current Streak", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = HabitzTheme.semantic.streakEmber)
                            Text("${state.streak.currentStreak}", style = MaterialTheme.typography.headlineMedium)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Longest Streak", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${state.streak.longestStreak}", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = state.streak.statusExplanation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Individual Habit Analytics Card
            state.analytics?.let { stats ->
                HabitzCard {
                    Text("Performance Overview", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricColumn("Rate", "${(stats.completionRate * 100).toInt()}%")
                        MetricColumn("Done", "${stats.completedCount}")
                        MetricColumn("Skipped", "${stats.skippedCount}")
                        MetricColumn("Missed", "${stats.missedCount}")
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "This month: ${(stats.currentMonthRate * 100).toInt()}% vs Last month: ${(stats.previousMonthRate * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    WeekdayBarChart(rates = stats.weekdayAdherence)
                }
            }

            // Habit-Specific Note for Today
            HabitzCard {
                Text("Today's Habit Note", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    placeholder = { Text("Add a private note for today's check-in...") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    OutlinedButton(onClick = { viewModel.togglePaused() }) {
                        Icon(if (habit.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (habit.isPaused) "Resume Habit" else "Pause Habit")
                    }
                    Button(onClick = { viewModel.saveTodayNote(noteDraft) }) {
                        Text("Save Note")
                    }
                }
            }

            // Reminders Summary
            HabitzCard {
                Text("Reminders (${state.reminders.size})", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                if (state.reminders.isEmpty()) {
                    Text("No reminders set. Tap Edit to add reminders.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    state.reminders.forEach { rem ->
                        Text(
                            text = "• ${HabitDayClock.formatTime(rem.hour, rem.minute, state.use24Hour)} · Snooze ${rem.snoozeMinutes}m" +
                                if (rem.isAlarmStyle) " · Alarm" else "",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }

    if (showManualDialog && habit != null) {
        ManualProgressDialog(
            habitName = habit.name,
            currentValue = state.todayRecord?.progressValue ?: 0.0,
            targetValue = state.activeSchedule?.targetValueSnapshot ?: habit.targetValue,
            unit = habit.unit,
            onDismiss = { showManualDialog = false },
            onSave = { v ->
                viewModel.logProgress(state.todayDate, v, explicitComplete = false)
                showManualDialog = false
            }
        )
    }

    if (showTimerDialog && habit != null) {
        DurationTimerDialog(
            habitName = habit.name,
            existingMinutes = state.todayRecord?.progressValue ?: 0.0,
            targetMinutes = state.activeSchedule?.targetValueSnapshot ?: habit.targetValue,
            onDismiss = { showTimerDialog = false },
            onSaveTotalMinutes = { mins ->
                viewModel.logProgress(state.todayDate, mins, explicitComplete = false)
                showTimerDialog = false
            }
        )
    }

    if (showDeleteConfirm && habit != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete \"${habit.name}\"?") },
            text = { Text("This permanently deletes the habit, its schedule history, and all logged records from this device.") },
            confirmButton = {
                Button(onClick = {
                    showDeleteConfirm = false
                    viewModel.deleteHabit(onBack)
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitHistoryScreen(
    onBack: () -> Unit,
    viewModel: HabitDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${state.habit?.name ?: "Habit"} History") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { pad ->
        if (state.records.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
                EmptyStateCard(
                    icon = Icons.Rounded.History,
                    title = "No history recorded yet",
                    description = "Completed, partial, and skipped occurrences will appear here with their original historical targets preserved."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.records, key = { it.date.toString() }) { rec ->
                    HabitzCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(HabitDayClock.formatDate(rec.date, "EEE, MMM d, yyyy"), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Progress: ${formatNumber(rec.progressValue)} / ${formatNumber(rec.targetValueSnapshot)} ${state.habit?.unit.orEmpty()}".trim(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(status = rec.status)
                        }
                        if (rec.note.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(rec.note, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
