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
import androidx.compose.foundation.shape.CircleShape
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
import com.habitztrackz.app.domain.model.HabitRecord
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.MoreVert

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

    var menuOpen by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (habit != null) {
                        IconButton(onClick = { onEdit(habit.id) }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit")
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "More")
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("History") },
                                    leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                    onClick = { menuOpen = false; onOpenHistory(habit.id) }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (habit.isPaused) "Resume" else "Pause") },
                                    leadingIcon = { Icon(if (habit.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, contentDescription = null) },
                                    onClick = { menuOpen = false; viewModel.togglePaused() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete") },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                                    onClick = { menuOpen = false; showDeleteConfirm = true }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { pad ->
        if (habit == null) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val accent = Color(habit.colorHex)
        val curProgress = state.todayRecord?.progressValue ?: 0.0
        val target = state.activeSchedule?.targetValueSnapshot ?: habit.targetValue
        val measurable = habit.type == HabitType.NUMERICAL || habit.type == HabitType.DURATION || habit.type == HabitType.LIMIT
        val isDone = state.todayStatus == HabitStatus.COMPLETED
        val isSkipped = state.todayStatus == HabitStatus.SKIPPED
        val daysSinceStart = (java.time.temporal.ChronoUnit.DAYS.between(habit.startDate, state.todayDate) + 1).coerceAtLeast(0)
        val completedDays = state.records.count { it.status == HabitStatus.COMPLETED }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Identity
            if (habit.customImagePath != null && File(habit.customImagePath).exists()) {
                AsyncImage(
                    model = File(habit.customImagePath),
                    contentDescription = habit.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(68.dp).clip(RoundedCornerShape(20.dp))
                )
            } else {
                Box(
                    modifier = Modifier.size(68.dp).clip(RoundedCornerShape(20.dp)).background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(HabitVisualCatalog.iconFor(habit.iconName), contentDescription = null, tint = accent, modifier = Modifier.size(36.dp))
                }
            }
            Column {
                Text(habit.name, style = MaterialTheme.typography.headlineMedium)
                val tagline = buildList {
                    add(habit.category)
                    if (habit.isPaused) add("Paused")
                    if (habit.description.isNotBlank()) add(habit.description)
                }.joinToString(" · ")
                Text(tagline, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }

            // Big numbers
            Row(Modifier.fillMaxWidth()) {
                BigStat("$daysSinceStart", "days", "Since starting", Modifier.weight(1f))
                BigStat("$completedDays", "days", "Completed", Modifier.weight(1f))
                BigStat("${state.streak.currentStreak}", "🔥", "Streak · best ${state.streak.longestStreak}", Modifier.weight(1f))
            }

            // Today (or a clear "paused" card with Resume)
            if (habit.isPaused) {
                HabitzCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = null)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Paused", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Tracking and reminders are off. Your streak is kept.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { viewModel.togglePaused() }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Resume habit")
                    }
                }
            } else {
                HabitzCard {
                    if (measurable) {
                        val ratio = if (target <= 0.0) 0f else (curProgress / target).toFloat().coerceIn(0f, 1f)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Today", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text("${formatNumber(curProgress)} / ${formatNumber(target)} ${habit.unit}".trim(), style = MaterialTheme.typography.titleMedium, color = accent)
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { ratio },
                            color = accent,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { viewModel.incrementToday(-1.0) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease by 1")
                            }
                            FilledTonalButton(onClick = { viewModel.incrementToday(1.0) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase by 1")
                            }
                            FilledTonalButton(
                                onClick = { if (habit.type == HabitType.DURATION) showTimerDialog = true else showManualDialog = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    if (habit.type == HabitType.DURATION) Icons.Rounded.Timer else Icons.Rounded.Edit,
                                    contentDescription = if (habit.type == HabitType.DURATION) "Timer" else "Enter amount"
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.logProgress(state.todayDate, target, explicitComplete = true) },
                            modifier = Modifier.weight(1f).height(50.dp),
                            colors = if (isDone) ButtonDefaults.buttonColors(containerColor = HabitzTheme.semantic.statusCompleted) else ButtonDefaults.buttonColors()
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (isDone) "Done today" else "Mark done")
                        }
                        if (!isDone) {
                            OutlinedButton(onClick = { viewModel.markSkipped(state.todayDate) }, modifier = Modifier.height(50.dp), enabled = !isSkipped) {
                                Text(if (isSkipped) "Skipped" else "Skip")
                            }
                        }
                    }
                }
            }

            // Month calendar
            HabitMonthCalendar(
                records = state.records,
                startDate = habit.startDate,
                today = state.todayDate,
                accent = accent
            )

            // Insights
            state.analytics?.let { stats ->
                HabitzCard {
                    Text("Insights", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricColumn("Rate", "${(stats.completionRate * 100).toInt()}%")
                        MetricColumn("Done", "${stats.completedCount}")
                        MetricColumn("Skipped", "${stats.skippedCount}")
                        MetricColumn("Missed", "${stats.missedCount}")
                    }
                    Spacer(Modifier.height(14.dp))
                    WeekdayBarChart(rates = stats.weekdayAdherence)
                }
            }

            // Note
            HabitzCard {
                Text("Note for today", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    placeholder = { Text("How did it go?") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (noteDraft != (state.todayRecord?.note ?: "")) {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { viewModel.saveTodayNote(noteDraft) }, modifier = Modifier.align(Alignment.End)) { Text("Save") }
                }
            }

            // Reminders
            HabitzCard(onClick = { onEdit(habit.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Reminders", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (habit.isPaused && state.reminders.isNotEmpty()) "Paused · reminders won't ring"
                            else if (state.reminders.isEmpty()) "None"
                            else state.reminders.sortedBy { it.hour * 60 + it.minute }.joinToString(", ") {
                                HabitDayClock.formatTime(it.hour, it.minute, state.use24Hour) + if (it.isAlarmStyle) " ⏰" else ""
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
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
                    description = "Completed, partial and skipped days will appear here."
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
private fun BigStat(value: String, unit: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, lineHeight = 38.sp)
            Spacer(Modifier.width(3.dp))
            Text(unit, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
        }
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One month of this habit: filled squares are done days. Arrows move between months. */
@Composable
private fun HabitMonthCalendar(records: List<HabitRecord>, startDate: java.time.LocalDate, today: java.time.LocalDate, accent: Color) {
    var month by remember { mutableStateOf(java.time.YearMonth.from(today)) }
    val byDate = remember(records) { records.associateBy { it.date } }
    val firstDow = java.time.temporal.WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek
    val days = (0L until 7L).map { firstDow.plus(it) }
    val first = month.atDay(1)
    val leading = ((first.dayOfWeek.value - firstDow.value) + 7) % 7
    val cells: List<java.time.LocalDate?> = List(leading) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    val semantic = HabitzTheme.semantic

    HabitzCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { month = month.minusMonths(1) }, enabled = month.atDay(1).isAfter(startDate)) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous month")
            }
            Text(
                month.format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.getDefault())),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { month = month.plusMonths(1) }, enabled = month < java.time.YearMonth.from(today)) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next month")
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            days.forEach { d ->
                Text(
                    d.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                (0 until 7).forEach { i ->
                    val date = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(3.dp)) {
                        if (date != null) {
                            val status = byDate[date]?.status
                            val bg = when {
                                status == HabitStatus.COMPLETED -> accent
                                status == HabitStatus.PARTIAL -> accent.copy(alpha = 0.45f)
                                status == HabitStatus.SKIPPED -> MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                                status == HabitStatus.MISSED -> semantic.statusMissed.copy(alpha = 0.35f)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                            val inactive = date.isAfter(today) || date.isBefore(startDate)
                            Box(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(if (inactive) bg.copy(alpha = 0.4f) else bg)
                                    .then(if (date == today) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(12.dp)) else Modifier),
                                contentAlignment = Alignment.Center
                            ) {
                                if (status == HabitStatus.COMPLETED) {
                                    Icon(Icons.Rounded.Check, contentDescription = "Done ${date.dayOfMonth}", tint = Color.White, modifier = Modifier.size(18.dp))
                                } else {
                                    Text(
                                        "${date.dayOfMonth}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (inactive) 0.5f else 1f)
                                    )
                                }
                            }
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
