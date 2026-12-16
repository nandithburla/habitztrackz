package com.habitztrackz.app.feature.dashboard

import androidx.compose.material.icons.rounded.Mic
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitztrackz.app.core.components.CircularProgressRing
import com.habitztrackz.app.core.components.DurationTimerDialog
import com.habitztrackz.app.core.components.EmptyStateCard
import com.habitztrackz.app.core.components.HabitVisualCatalog
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.components.ManualProgressDialog
import com.habitztrackz.app.core.components.SectionHeader
import com.habitztrackz.app.core.components.StatusPill
import com.habitztrackz.app.core.components.formatNumber
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.core.theme.HabitzTheme
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import com.habitztrackz.app.domain.model.HabitWithTodayState
import com.habitztrackz.app.domain.model.DaySummary
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.Button
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.BorderStroke
import androidx.activity.compose.BackHandler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onCreateHabit: () -> Unit,
    onOpenHabitDetail: (Long) -> Unit,
    onOpenAchievements: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenAssistant: () -> Unit,
    onEditHabit: (Long) -> Unit = {},
    onOpenHistory: (Long) -> Unit = {},
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showSearch by remember { mutableStateOf(false) }
    var manualEntryTarget by remember { mutableStateOf<HabitWithTodayState?>(null) }
    var timerTarget by remember { mutableStateOf<HabitWithTodayState?>(null) }
    // Selection mode: long-press "Select", then tap habits; the top bar turns into bulk actions.
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    val selectionMode = selectedIds.isNotEmpty()
    var confirmDelete by remember { mutableStateOf<List<HabitWithTodayState>>(emptyList()) }
    BackHandler(enabled = selectionMode) { selectedIds = emptySet() }
    fun toggleSelected(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        val res = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = if (state.lastUndoHabitId != null) "Undo" else null,
            duration = SnackbarDuration.Short
        )
        if (res == SnackbarResult.ActionPerformed) {
            viewModel.undoLastAction()
        } else {
            viewModel.clearSnackbar()
        }
    }

    Scaffold(
        topBar = {
            if (selectionMode) {
                val chosen = state.todayHabits.filter { it.habit.id in selectedIds }
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { selectedIds = emptySet() }) { Icon(Icons.Rounded.Close, contentDescription = "Cancel selection") }
                    },
                    title = { Text("${selectedIds.size} selected") },
                    actions = {
                        IconButton(onClick = { selectedIds = state.todayHabits.map { it.habit.id }.toSet() }) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                        }
                        if (chosen.any { !it.habit.isPaused }) {
                            IconButton(onClick = {
                                viewModel.setPaused(chosen.filter { !it.habit.isPaused }, paused = true)
                                selectedIds = emptySet()
                            }) { Icon(Icons.Rounded.Pause, contentDescription = "Pause selected") }
                        }
                        if (chosen.any { it.habit.isPaused }) {
                            IconButton(onClick = {
                                viewModel.setPaused(chosen.filter { it.habit.isPaused }, paused = false)
                                selectedIds = emptySet()
                            }) { Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume selected") }
                        }
                        IconButton(onClick = { confirmDelete = chosen }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete selected")
                        }
                    }
                )
            } else TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (state.profileName.isNotBlank()) "Hi, ${state.profileName}" else "HabitzTrackz",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = HabitDayClock.formatDate(state.todayDate, "EEEE, MMM d"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showSearch = !showSearch }) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search habits")
                    }
                    IconButton(onClick = onOpenAchievements) {
                        Icon(Icons.Rounded.EmojiEvents, contentDescription = "Achievements")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                }
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallFloatingActionButton(
                    onClick = onOpenAssistant,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Assistant")
                }
                FloatingActionButton(
                    onClick = onCreateHabit,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Create habit")
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { pad ->
        val habitCard: @Composable (HabitWithTodayState, Boolean, Boolean) -> Unit = { item, compact, showStreak ->
            HabitDashboardCard(
                item = item,
                compact = compact,
                showStreak = showStreak,
                selectionMode = selectionMode,
                selected = item.habit.id in selectedIds,
                onOpenDetail = { if (selectionMode) toggleSelected(item.habit.id) else onOpenHabitDetail(item.habit.id) },
                onToggleComplete = { if (selectionMode) toggleSelected(item.habit.id) else viewModel.toggleComplete(item) },
                onIncrement = { viewModel.incrementProgress(item, 1.0) },
                onDecrement = { viewModel.incrementProgress(item, -1.0) },
                onOpenManualEntry = { if (!viewModel.askToResumeIfPaused(item, AfterResume.OpenManualEntry)) manualEntryTarget = item },
                onOpenTimer = { if (!viewModel.askToResumeIfPaused(item, AfterResume.OpenTimer)) timerTarget = item },
                onSkip = { viewModel.skipHabitToday(item) },
                onEdit = { onEditHabit(item.habit.id) },
                onHistory = { onOpenHistory(item.habit.id) },
                onTogglePause = { viewModel.setPaused(listOf(item), paused = !item.habit.isPaused) },
                onDelete = { confirmDelete = listOf(item) },
                onSelect = { toggleSelected(item.habit.id) }
            )
        }
        val pausedHabits = state.todayHabits.filter { it.effectiveStatus == HabitStatus.PAUSED }
        val pendingHabits = state.todayHabits.filter {
            it.effectiveStatus != HabitStatus.COMPLETED && it.effectiveStatus != HabitStatus.SKIPPED &&
                it.effectiveStatus != HabitStatus.PAUSED
        }
        val completedHabits = state.todayHabits.filter {
            it.effectiveStatus == HabitStatus.COMPLETED || it.effectiveStatus == HabitStatus.SKIPPED
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Optional APK Update Banner
            if (state.availableUpdate != null) {
                item(key = "update_banner") {
                    HabitzCard(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        onClick = onOpenUpdates
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Update available: v${state.availableUpdate!!.versionName}", style = MaterialTheme.typography.titleSmall)
                                Text("Tap to view release notes and verify APK", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            // Inline Search Field
            if (showSearch) {
                item(key = "search_bar") {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::setSearchQuery,
                        placeholder = { Text("Search habits, categories, groups...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "week_strip") { WeekStrip(state.weekDays, state.todayDate) }
            item(key = "hero_summary") { DetailedHeroSummary(state) }

            val upcomingReminders = state.todayHabits
                .filter { it.effectiveStatus != HabitStatus.COMPLETED }
                .flatMap { item ->
                    item.reminders.filter { it.isEnabled }.map { rem ->
                        Triple(item.habit.id, item.habit.name, HabitDayClock.formatTime(rem.hour, rem.minute, state.preferences.use24HourFormat))
                    }
                }
                .take(4)

            if (upcomingReminders.isNotEmpty()) {
                item(key = "reminders_strip") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        upcomingReminders.forEach { (habitId, name, timeStr) ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.clickable { onOpenHabitDetail(habitId) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.Alarm, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text("$timeStr · $name", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Category filter chips
            if (state.categories.size > 1) {
                item(key = "category_filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = state.selectedCategory == null,
                            onClick = { viewModel.setCategoryFilter(null) },
                            label = { Text("All") }
                        )
                        state.categories.forEach { cat ->
                            FilterChip(
                                selected = state.selectedCategory == cat,
                                onClick = { viewModel.setCategoryFilter(if (state.selectedCategory == cat) null else cat) },
                                label = { Text(cat) }
                            )
                        }
                    }
                }
            }

            // Empty State
            if (!state.isLoading && state.todayHabits.isEmpty()) {
                item(key = "empty_habits") {
                    EmptyStateCard(
                        icon = Icons.Rounded.Add,
                        title = "No habits scheduled yet",
                        description = "Tap + to create your first habit, or tap the mic and tell the assistant.",
                        actionLabel = "Create First Habit",
                        onAction = onCreateHabit
                    )
                }
            } else {
                if (pendingHabits.isNotEmpty()) {
                    item(key = "pending_header") {
                        SectionHeader(title = "Pending (${pendingHabits.size})")
                    }
                    items(pendingHabits, key = { "pending_${it.habit.id}" }) { item ->
                        habitCard(item, false, true)
                    }
                }

                if (pausedHabits.isNotEmpty()) {
                    item(key = "paused_header") {
                        SectionHeader(title = "Paused (${pausedHabits.size})")
                    }
                    items(pausedHabits, key = { "paused_${it.habit.id}" }) { item ->
                        habitCard(item, true, false)
                    }
                }

                if (completedHabits.isNotEmpty()) {
                    item(key = "completed_header") {
                        SectionHeader(title = "Completed & Skipped (${completedHabits.size})")
                    }
                    items(completedHabits, key = { "done_${it.habit.id}" }) { item ->
                        habitCard(item, false, true)
                    }
                }
            }
        }
    }

    if (confirmDelete.isNotEmpty()) {
        val list = confirmDelete
        AlertDialog(
            onDismissRequest = { confirmDelete = emptyList() },
            icon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
            title = { Text(if (list.size == 1) "Delete \"${list[0].habit.name}\"?" else "Delete ${list.size} habits?") },
            text = { Text("Their history and reminders are deleted from this phone. This can't be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.delete(list)
                        confirmDelete = emptyList()
                        selectedIds = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = emptyList() }) { Text("Cancel") } }
        )
    }

    val pausedPrompt by viewModel.pausedPrompt.collectAsStateWithLifecycle()
    pausedPrompt?.let { prompt ->
        val name = prompt.item.habit.name
        val confirm = when (prompt.then) {
            AfterResume.Complete -> "Resume & mark done"
            AfterResume.Skip -> "Resume & skip today"
            is AfterResume.Increment -> "Resume & update"
            else -> "Resume"
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissPausedPrompt,
            icon = { Icon(Icons.Rounded.Pause, contentDescription = null) },
            title = { Text("$name is paused") },
            text = { Text("Resume it to track it again.") },
            confirmButton = {
                Button(onClick = {
                    when (viewModel.resumeFromPrompt()?.then) {
                        AfterResume.OpenManualEntry -> manualEntryTarget = prompt.item.copy(effectiveStatus = HabitStatus.PENDING)
                        AfterResume.OpenTimer -> timerTarget = prompt.item.copy(effectiveStatus = HabitStatus.PENDING)
                        else -> Unit
                    }
                }) { Text(confirm) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissPausedPrompt) { Text("Not now") } }
        )
    }

    manualEntryTarget?.let { target ->
        ManualProgressDialog(
            habitName = target.habit.name,
            currentValue = target.todayRecord?.progressValue ?: 0.0,
            targetValue = target.activeSchedule.targetValueSnapshot,
            unit = target.habit.unit,
            onDismiss = { manualEntryTarget = null },
            onSave = { value ->
                viewModel.setManualProgress(target, value)
                manualEntryTarget = null
            }
        )
    }

    timerTarget?.let { target ->
        DurationTimerDialog(
            habitName = target.habit.name,
            existingMinutes = target.todayRecord?.progressValue ?: 0.0,
            targetMinutes = target.activeSchedule.targetValueSnapshot,
            onDismiss = { timerTarget = null },
            onSaveTotalMinutes = { mins ->
                viewModel.setManualProgress(target, mins)
                timerTarget = null
            }
        )
    }

}

@Composable
private fun DetailedHeroSummary(state: DashboardUiState) {
    val pct = (state.completionFraction * 100).toInt()
    val remaining = (state.totalScheduledCount - state.completedCount).coerceAtLeast(0)
    HabitzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressRing(progress = state.completionFraction, size = 58.dp, strokeWidth = 7.dp) {
                Text("$pct%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        state.totalScheduledCount == 0 -> "Nothing scheduled today"
                        remaining == 0 -> "All done today"
                        else -> "${state.completedCount} of ${state.totalScheduledCount} done"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                if (remaining > 0) {
                    Text("$remaining left", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.bestActiveStreak > 0) StreakPill(state.bestActiveStreak)
        }
    }
}

/** This week at a glance: green = all done, amber = some done, red = missed, grey = nothing yet. */
@Composable
private fun WeekStrip(days: List<DaySummary>, today: java.time.LocalDate) {
    if (days.isEmpty()) return
    val semantic = HabitzTheme.semantic
    Row(Modifier.fillMaxWidth()) {
        days.forEach { d ->
            val isToday = d.date == today
            val future = d.date.isAfter(today)
            val dot = when {
                future || d.scheduledCount == 0 -> MaterialTheme.colorScheme.outline
                d.completedCount == d.scheduledCount -> semantic.statusCompleted
                d.completedCount > 0 || d.partialCount > 0 -> semantic.streakEmber
                d.date.isBefore(today) -> semantic.statusMissed
                else -> MaterialTheme.colorScheme.outline
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (isToday) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    d.date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    color = if (future) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
            }
        }
    }
}

@Composable
private fun StreakPill(count: Int) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("$count", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(2.dp))
            Icon(Icons.Rounded.LocalFireDepartment, contentDescription = "day streak", tint = HabitzTheme.semantic.streakEmber, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun CheckCircle(done: Boolean, name: String, paused: Boolean = false, onClick: () -> Unit) {
    val green = HabitzTheme.semantic.statusCompleted
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(if (done) green else Color.Transparent)
            .border(2.dp, if (done) green else MaterialTheme.colorScheme.outline, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (paused) Icons.Rounded.Pause else Icons.Rounded.Check,
            contentDescription = when {
                paused -> "$name is paused. Resume it"
                done -> "Mark $name not done"
                else -> "Complete $name"
            },
            tint = if (done) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(22.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HabitDashboardCard(
    item: HabitWithTodayState,
    compact: Boolean,
    showStreak: Boolean,
    onOpenDetail: () -> Unit,
    onToggleComplete: () -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onOpenManualEntry: () -> Unit,
    onOpenTimer: () -> Unit,
    onSkip: () -> Unit,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onEdit: () -> Unit = {},
    onHistory: () -> Unit = {},
    onTogglePause: () -> Unit = {},
    onDelete: () -> Unit = {},
    onSelect: () -> Unit = {}
) {
    val accent = Color(item.habit.colorHex)
    val isDone = item.effectiveStatus == HabitStatus.COMPLETED
    val isSkipped = item.effectiveStatus == HabitStatus.SKIPPED
    val isPaused = item.effectiveStatus == HabitStatus.PAUSED
    val curVal = item.todayRecord?.progressValue ?: 0.0
    val targetVal = item.activeSchedule.targetValueSnapshot
    val measurable = item.habit.type == HabitType.NUMERICAL || item.habit.type == HabitType.DURATION || item.habit.type == HabitType.LIMIT
    var menuOpen by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(24.dp)

    Box {
        Surface(
            shape = shape,
            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .combinedClickable(onClick = onOpenDetail, onLongClick = { if (selectionMode) onSelect() else menuOpen = true })
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(HabitVisualCatalog.iconFor(item.habit.iconName), contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.habit.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (isDone || isSkipped || isPaused) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                        val nextReminder = item.reminders.filter { it.isEnabled }.minByOrNull { it.hour * 60 + it.minute }
                        val subtitle = when {
                            isPaused -> "Paused · tap the circle to resume"
                            isSkipped -> "Skipped today"
                            item.habit.type == HabitType.QUIT_AVOID -> if (isDone) "Avoided today" else "Avoid"
                            item.habit.type == HabitType.LIMIT -> "${formatNumber(curVal)} / ${formatNumber(targetVal)} ${item.habit.unit} max".trim()
                            measurable -> "${formatNumber(curVal)} / ${formatNumber(targetVal)} ${item.habit.unit}".trim()
                            nextReminder != null -> (if (nextReminder.isAlarmStyle) "⏰ " else "") +
                                HabitDayClock.formatTime(nextReminder.hour, nextReminder.minute, android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current))
                            else -> item.habit.category
                        }
                        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (showStreak && item.streak.currentStreak > 0) {
                        StreakPill(item.streak.currentStreak)
                        Spacer(Modifier.width(10.dp))
                    }
                    if (selectionMode) {
                        Checkbox(checked = selected, onCheckedChange = { onSelect() })
                    } else {
                        CheckCircle(done = isDone, name = item.habit.name, paused = isPaused, onClick = onToggleComplete)
                    }
                }

                if (!compact && !selectionMode && measurable && !isSkipped) {
                    Spacer(Modifier.height(12.dp))
                    val ratio = if (targetVal <= 0.0) 0f else (curVal / targetVal).toFloat().coerceIn(0f, 1f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(
                            progress = { ratio },
                            color = if (item.effectiveStatus == HabitStatus.MISSED) HabitzTheme.semantic.statusMissed else accent,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        FilledTonalIconButton(onClick = onDecrement, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease", modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        FilledTonalIconButton(onClick = onIncrement, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase", modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        FilledTonalIconButton(
                            onClick = if (item.habit.type == HabitType.DURATION) onOpenTimer else onOpenManualEntry,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                if (item.habit.type == HabitType.DURATION) Icons.Rounded.Timer else Icons.Rounded.Edit,
                                contentDescription = if (item.habit.type == HabitType.DURATION) "Open timer" else "Enter amount",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            fun pick(action: () -> Unit) { menuOpen = false; action() }
            DropdownMenuItem(text = { Text("Open") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) }, onClick = { pick(onOpenDetail) })
            DropdownMenuItem(text = { Text("Edit") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { pick(onEdit) })
            DropdownMenuItem(text = { Text("History") }, leadingIcon = { Icon(Icons.Rounded.History, null) }, onClick = { pick(onHistory) })
            if (!isDone && !isSkipped && !isPaused) {
                DropdownMenuItem(text = { Text("Skip today") }, leadingIcon = { Icon(Icons.Rounded.SkipNext, null) }, onClick = { pick(onSkip) })
            }
            DropdownMenuItem(
                text = { Text(if (item.habit.isPaused) "Resume" else "Pause") },
                leadingIcon = { Icon(if (item.habit.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null) },
                onClick = { pick(onTogglePause) }
            )
            DropdownMenuItem(text = { Text("Select") }, leadingIcon = { Icon(Icons.Rounded.Checklist, null) }, onClick = { pick(onSelect) })
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { pick(onDelete) }
            )
        }
    }
}
