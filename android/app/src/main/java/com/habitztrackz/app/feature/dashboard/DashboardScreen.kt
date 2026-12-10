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
import androidx.compose.material.icons.rounded.DashboardCustomize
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
import com.habitztrackz.app.domain.model.DashboardStyle
import com.habitztrackz.app.domain.model.DashboardTemplate
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import com.habitztrackz.app.domain.model.HabitWithTodayState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onCreateHabit: () -> Unit,
    onOpenHabitDetail: (Long) -> Unit,
    onOpenAchievements: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenAssistant: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showSearch by remember { mutableStateOf(false) }
    var showDashboardConfig by remember { mutableStateOf(false) }
    var manualEntryTarget by remember { mutableStateOf<HabitWithTodayState?>(null) }
    var timerTarget by remember { mutableStateOf<HabitWithTodayState?>(null) }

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
            TopAppBar(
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
                    IconButton(onClick = { showDashboardConfig = true }) {
                        Icon(Icons.Rounded.DashboardCustomize, contentDescription = "Dashboard layout")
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
        val pendingHabits = state.todayHabits.filter {
            it.effectiveStatus != HabitStatus.COMPLETED && it.effectiveStatus != HabitStatus.SKIPPED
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

            // Dashboard Mode Switcher (Minimal / Detailed / Template)
            item(key = "mode_chips") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DashboardStyle.entries.forEach { style ->
                        FilterChip(
                            selected = state.preferences.dashboardStyle == style,
                            onClick = { viewModel.setDashboardStyle(style) },
                            label = { Text(style.displayName) }
                        )
                    }
                }
            }

            // Hero Summary Card adapted by DashboardStyle
            item(key = "hero_summary") {
                when (state.preferences.dashboardStyle) {
                    DashboardStyle.MINIMAL -> MinimalHeroSummary(state)
                    DashboardStyle.DETAILED -> DetailedHeroSummary(state)
                    DashboardStyle.CUSTOM_TEMPLATE -> TemplateHeroSummary(state, onCustomize = { showDashboardConfig = true })
                }
            }

            // Upcoming reminders strip (Detailed or Template with reminders enabled)
            val showReminders = state.preferences.dashboardStyle == DashboardStyle.DETAILED ||
                (state.preferences.dashboardStyle == DashboardStyle.CUSTOM_TEMPLATE && state.preferences.showRemindersOnDashboard)
            val upcomingReminders = state.todayHabits
                .filter { it.effectiveStatus != HabitStatus.COMPLETED }
                .flatMap { item ->
                    item.reminders.filter { it.isEnabled }.map { rem ->
                        Triple(item.habit.id, item.habit.name, HabitDayClock.formatTime(rem.hour, rem.minute, state.preferences.use24HourFormat))
                    }
                }
                .take(4)

            if (showReminders && upcomingReminders.isNotEmpty()) {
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

            // Category Filter Chips (Detailed & Template)
            if (state.preferences.dashboardStyle != DashboardStyle.MINIMAL && state.categories.size > 1) {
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
                        description = "Create your first Yes/No, measurable, timed, quit, or limit habit. Everything works completely offline.",
                        actionLabel = "Create First Habit",
                        onAction = onCreateHabit
                    )
                }
            } else {
                val isCompact = state.preferences.dashboardStyle == DashboardStyle.MINIMAL ||
                    (state.preferences.dashboardStyle == DashboardStyle.CUSTOM_TEMPLATE &&
                        state.preferences.dashboardTemplate == DashboardTemplate.COMPACT_TRACKER)

                if (pendingHabits.isNotEmpty()) {
                    item(key = "pending_header") {
                        SectionHeader(
                            title = "Pending (${pendingHabits.size})",
                            subtitle = if (state.preferences.dashboardStyle == DashboardStyle.CUSTOM_TEMPLATE &&
                                state.preferences.dashboardTemplate == DashboardTemplate.MORNING_EVENING
                            ) "Sorted by priority" else null
                        )
                    }
                    val orderedPending = if (state.preferences.dashboardTemplate == DashboardTemplate.MORNING_EVENING) {
                        pendingHabits.sortedByDescending { it.habit.priority.sortWeight }
                    } else pendingHabits

                    items(orderedPending, key = { "pending_${it.habit.id}" }) { item ->
                        HabitDashboardCard(
                            item = item,
                            compact = isCompact,
                            showStreak = state.preferences.dashboardStyle != DashboardStyle.MINIMAL,
                            onOpenDetail = { onOpenHabitDetail(item.habit.id) },
                            onToggleComplete = { viewModel.toggleComplete(item) },
                            onIncrement = { viewModel.incrementProgress(item, 1.0) },
                            onDecrement = { viewModel.incrementProgress(item, -1.0) },
                            onOpenManualEntry = { manualEntryTarget = item },
                            onOpenTimer = { timerTarget = item },
                            onSkip = { viewModel.skipHabitToday(item) }
                        )
                    }
                }

                if (completedHabits.isNotEmpty()) {
                    item(key = "completed_header") {
                        SectionHeader(title = "Completed & Skipped (${completedHabits.size})")
                    }
                    items(completedHabits, key = { "done_${it.habit.id}" }) { item ->
                        HabitDashboardCard(
                            item = item,
                            compact = isCompact,
                            showStreak = state.preferences.dashboardStyle != DashboardStyle.MINIMAL,
                            onOpenDetail = { onOpenHabitDetail(item.habit.id) },
                            onToggleComplete = { viewModel.toggleComplete(item) },
                            onIncrement = { viewModel.incrementProgress(item, 1.0) },
                            onDecrement = { viewModel.incrementProgress(item, -1.0) },
                            onOpenManualEntry = { manualEntryTarget = item },
                            onOpenTimer = { timerTarget = item },
                            onSkip = { viewModel.skipHabitToday(item) }
                        )
                    }
                }
            }
        }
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

    if (showDashboardConfig) {
        DashboardTemplateDialog(
            currentTemplate = state.preferences.dashboardTemplate,
            showReminders = state.preferences.showRemindersOnDashboard,
            showStats = state.preferences.showStatsOnDashboard,
            onSelectTemplate = { viewModel.setDashboardTemplate(it) },
            onUpdateSections = { r, s -> viewModel.updateTemplateSections(r, s) },
            onDismiss = { showDashboardConfig = false }
        )
    }
}

@Composable
private fun MinimalHeroSummary(state: DashboardUiState) {
    val pct = (state.completionFraction * 100).toInt()
    HabitzCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Today's Progress", style = MaterialTheme.typography.titleMedium)
                Text(
                    "${state.completedCount} of ${state.totalScheduledCount} completed",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("$pct%", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { state.completionFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
        )
    }
}

@Composable
private fun DetailedHeroSummary(state: DashboardUiState) {
    val pct = (state.completionFraction * 100).toInt()
    HabitzCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularProgressRing(progress = state.completionFraction, size = 80.dp, strokeWidth = 9.dp) {
                Text("$pct%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (state.totalScheduledCount > 0 && state.completedCount == state.totalScheduledCount) {
                        "Perfect Day Achieved!"
                    } else {
                        "${state.completedCount} of ${state.totalScheduledCount} habits done"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${(state.totalScheduledCount - state.completedCount).coerceAtLeast(0)} remaining today",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        tint = HabitzTheme.semantic.streakEmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Top active streak: ${state.bestActiveStreak}",
                        style = MaterialTheme.typography.labelLarge,
                        color = HabitzTheme.semantic.streakEmber
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplateHeroSummary(state: DashboardUiState, onCustomize: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.preferences.showStatsOnDashboard) {
            DetailedHeroSummary(state)
        } else {
            MinimalHeroSummary(state)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Template: ${state.preferences.dashboardTemplate.displayName}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onCustomize) { Text("Customize") }
        }
    }
}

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
    onSkip: () -> Unit
) {
    val accent = Color(item.habit.colorHex)
    val isDone = item.effectiveStatus == HabitStatus.COMPLETED
    val curVal = item.todayRecord?.progressValue ?: 0.0
    val targetVal = item.activeSchedule.targetValueSnapshot

    HabitzCard(onClick = onOpenDetail) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = HabitVisualCatalog.iconFor(item.habit.iconName),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.habit.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val subtitle = when (item.habit.type) {
                        HabitType.YES_NO -> item.habit.category
                        HabitType.QUIT_AVOID -> if (isDone) "Avoided today" else "Avoid · ${item.habit.category}"
                        HabitType.LIMIT -> "${formatNumber(curVal)} / ${formatNumber(targetVal)} ${item.habit.unit} max".trim()
                        HabitType.NUMERICAL, HabitType.DURATION -> "${formatNumber(curVal)} / ${formatNumber(targetVal)} ${item.habit.unit}".trim()
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (showStreak && item.streak.currentStreak > 0) {
                        Text(
                            text = "🔥 ${item.streak.currentStreak}",
                            style = MaterialTheme.typography.labelSmall,
                            color = HabitzTheme.semantic.streakEmber
                        )
                    }
                }
            }

            // Primary Quick Action Control
            FilledIconButton(
                onClick = onToggleComplete,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isDone) HabitzTheme.semantic.statusCompleted else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (isDone) Color.White else MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Complete ${item.habit.name}")
            }
        }

        if (!compact && (item.habit.type == HabitType.NUMERICAL || item.habit.type == HabitType.DURATION || item.habit.type == HabitType.LIMIT)) {
            Spacer(Modifier.height(10.dp))
            val ratio = if (targetVal <= 0.0) 0f else (curVal / targetVal).toFloat().coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { ratio },
                color = if (item.effectiveStatus == HabitStatus.MISSED) HabitzTheme.semantic.statusMissed else accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatusPill(status = item.effectiveStatus)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilledTonalIconButton(onClick = onDecrement, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Decrement", modifier = Modifier.size(18.dp))
                    }
                    FilledTonalIconButton(onClick = onIncrement, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increment", modifier = Modifier.size(18.dp))
                    }
                    if (item.habit.type == HabitType.DURATION) {
                        FilledTonalIconButton(onClick = onOpenTimer, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Timer, contentDescription = "Open timer", modifier = Modifier.size(18.dp))
                        }
                    } else {
                        FilledTonalIconButton(onClick = onOpenManualEntry, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Manual entry", modifier = Modifier.size(18.dp))
                        }
                    }
                    if (!isDone) {
                        FilledTonalIconButton(onClick = onSkip, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Skip today", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        } else if (!compact && !isDone) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(status = item.effectiveStatus)
                TextButton(onClick = onSkip) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Skip")
                }
            }
        }
    }
}

@Composable
private fun DashboardTemplateDialog(
    currentTemplate: DashboardTemplate,
    showReminders: Boolean,
    showStats: Boolean,
    onSelectTemplate: (DashboardTemplate) -> Unit,
    onUpdateSections: (Boolean, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dashboard Template (V1.0)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Select a preset template and toggle dashboard sections. Full drag-and-drop editing arrives in V1.1.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DashboardTemplate.entries.forEach { tpl ->
                    FilterChip(
                        selected = tpl == currentTemplate,
                        onClick = { onSelectTemplate(tpl) },
                        label = { Text("${tpl.displayName} — ${tpl.description}") }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Show reminders strip")
                    Switch(checked = showReminders, onCheckedChange = { onUpdateSections(it, showStats) })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Show detailed stats ring")
                    Switch(checked = showStats, onCheckedChange = { onUpdateSections(showReminders, it) })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
