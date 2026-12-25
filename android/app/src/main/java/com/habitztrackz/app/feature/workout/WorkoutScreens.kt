package com.habitztrackz.app.feature.workout

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitztrackz.app.core.apps.AppSpace
import com.habitztrackz.app.core.apps.NumberField
import com.habitztrackz.app.core.apps.TimeOfDayDialog
import com.habitztrackz.app.core.apps.formatMinutes
import com.habitztrackz.app.core.apps.rememberIs24Hour
import com.habitztrackz.app.core.components.EmptyStateCard
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.data.local.tools.WorkoutDayEntity
import com.habitztrackz.app.data.local.tools.WorkoutExerciseEntity
import com.habitztrackz.app.feature.coach.rememberPlanImporter
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val accent get() = AppSpace.WORKOUT.accent

private fun shortDay(iso: Int) = DayOfWeek.of(iso).getDisplayName(TextStyle.SHORT, Locale.getDefault())

private fun restText(seconds: Int) = if (seconds >= 60) "%d:%02d".format(seconds / 60, seconds % 60) else "${seconds}s"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkoutScaffold(
    title: String,
    onOpenSettings: () -> Unit,
    actions: @Composable () -> Unit = {},
    fab: @Composable () -> Unit = {},
    snackbar: SnackbarHostState? = null,
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        floatingActionButton = fab,
        snackbarHost = { snackbar?.let { SnackbarHost(it) } },
        topBar = {
            TopAppBar(
                title = { Text(title) },
                actions = {
                    actions()
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Rounded.Settings, contentDescription = "Settings") }
                }
            )
        },
        content = content
    )
}

// ------------------------------------------------------------------------------------------------ Today

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkoutTodayScreen(
    onOpenSession: (Long) -> Unit,
    onOpenSplit: () -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: WorkoutViewModel = hiltViewModel()
) {
    val lastWeights by viewModel.lastWeights.collectAsStateWithLifecycle()
    val days by viewModel.days.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val reminder by viewModel.reminder.collectAsStateWithLifecycle()
    val weekday = viewModel.today.dayOfWeek.value
    val todayPlan = days.firstOrNull { weekday in it.weekdays }
    val active = sessions.firstOrNull { it.session.finishedAtEpochMs == null }
    val doneToday = sessions.filter { it.session.dateIso == viewModel.today.toString() && it.session.finishedAtEpochMs != null }

    WorkoutScaffold(
        "Today's workout",
        onOpenSettings,
        fab = {
            SmallFloatingActionButton(
                onClick = onOpenAssistant,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ) { Icon(Icons.Rounded.AutoAwesome, contentDescription = "Workout assistant") }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            // Room for the button, so it never covers the last card.
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (active != null) {
                item {
                    HabitzCard(containerColor = accent.copy(alpha = 0.14f), onClick = { onOpenSession(active.session.id) }) {
                        Text("Workout in progress", style = MaterialTheme.typography.labelLarge, color = accent)
                        Text(active.session.dayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("${active.setCount} sets logged", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { onOpenSession(active.session.id) },
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Continue workout") }
                    }
                }
            }
            item {
                HabitzCard {
                    val title = when {
                        todayPlan != null -> "${todayPlan.day.name} day"
                        days.isEmpty() -> "No split yet"
                        else -> "Rest day"
                    }
                    Text(
                        viewModel.today.format(DateTimeFormatter.ofPattern("EEEE, d MMM")),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    if (todayPlan != null) {
                        Spacer(Modifier.height(6.dp))
                        todayPlan.exercises.forEach { e ->
                            Text(
                                "• ${e.name} · ${e.targetSets} × ${e.targetReps}" +
                                    (lastWeights[e.name.trim().lowercase()].orEmpty().ifBlank { e.startWeight }.let { if (it.isBlank()) "" else " · $it" }),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        if (active == null) {
                            Button(
                                onClick = { viewModel.startWorkout(todayPlan.day.id, onOpenSession) },
                                colors = ButtonDefaults.buttonColors(containerColor = accent),
                                modifier = Modifier.fillMaxWidth().height(50.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (doneToday.isEmpty()) "Start ${todayPlan.day.name} workout" else "Start another ${todayPlan.day.name} workout")
                            }
                        }
                    } else {
                        Text(
                            if (days.isEmpty()) "Add days to your split to plan your week." else "Recover, eat your calories and sleep well. You can still train any day below.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (doneToday.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Done today: ${doneToday.joinToString { it.session.dayName }} ✓", style = MaterialTheme.typography.bodyMedium, color = accent)
                    }
                }
            }
            if (active == null && days.isNotEmpty()) {
                item { Text("Train another day", style = MaterialTheme.typography.titleMedium) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        days.filter { it != todayPlan }.forEach { d ->
                            OutlinedButton(onClick = { viewModel.startWorkout(d.day.id, onOpenSession) }) { Text(d.day.name) }
                        }
                        OutlinedButton(onClick = { viewModel.startWorkout(null, onOpenSession) }) { Text("Free workout") }
                    }
                }
            }
            item { WeekCard(days, weekday, onOpenSplit) }
            item { WorkoutReminderCard(reminder, viewModel::setReminder) }
        }
    }
}

@Composable
private fun WeekCard(days: List<DayPlan>, today: Int, onOpenSplit: () -> Unit) {
    HabitzCard(onClick = onOpenSplit) {
        Text("This week", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (1..7).forEach { wd ->
                val plan = days.firstOrNull { wd in it.weekdays }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        shortDay(wd),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (wd == today) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (wd == today) FontWeight.Bold else FontWeight.Normal
                    )
                    Text(
                        plan?.day?.name?.take(5) ?: "Rest",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (plan == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkoutReminderCard(reminder: WorkoutReminder, onChange: (Boolean, Int) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val is24 = rememberIs24Hour()
    HabitzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Workout-day reminder", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (reminder.on) "On training days at ${formatMinutes(reminder.minutes, is24)}" else "Off",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = reminder.on, onCheckedChange = { onChange(it, reminder.minutes) })
        }
        if (reminder.on) TextButton(onClick = { picking = true }) { Text("Change time") }
    }
    if (picking) {
        TimeOfDayDialog(reminder.minutes, onDismiss = { picking = false }) { m ->
            picking = false
            onChange(true, m)
        }
    }
}

// ------------------------------------------------------------------------------------------------ Split

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkoutSplitScreen(onOpenSettings: () -> Unit, viewModel: WorkoutViewModel = hiltViewModel()) {
    val days by viewModel.days.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<WorkoutExerciseEntity?>(null) }
    var renaming by remember { mutableStateOf<WorkoutDayEntity?>(null) }
    var deletingDay by remember { mutableStateOf<WorkoutDayEntity?>(null) }
    var addingDay by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val importPlan = rememberPlanImporter(onMessage = { snackbar.showSnackbar(it) })

    WorkoutScaffold(
        "Your split",
        onOpenSettings,
        snackbar = snackbar,
        actions = {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Add a day") }, onClick = { menu = false; addingDay = true })
                DropdownMenuItem(text = { Text("Import my plan") }, onClick = { menu = false; importPlan() })
                DropdownMenuItem(text = { Text("Add the PPLUL days again") }, onClick = { menu = false; viewModel.restorePpl() })
            }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    "Tap the weekdays to choose when you train each day.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (days.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.FitnessCenter,
                        title = "No days in your split",
                        description = "Add the Push / Pull / Legs / Upper / Lower days, or make your own.",
                        actionLabel = "Add PPLUL",
                        onAction = viewModel::restorePpl
                    )
                }
            }
            items(days, key = { it.day.id }) { plan ->
                HabitzCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(plan.day.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { renaming = plan.day }) { Icon(Icons.Rounded.Edit, contentDescription = "Rename ${plan.day.name}") }
                        IconButton(onClick = { deletingDay = plan.day }) { Icon(Icons.Rounded.Delete, contentDescription = "Delete ${plan.day.name}") }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..7).forEach { wd ->
                            FilterChip(
                                selected = wd in plan.weekdays,
                                onClick = { viewModel.toggleWeekday(plan.day, wd) },
                                label = { Text(shortDay(wd)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    plan.exercises.forEach { e ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                                Text(e.name, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "${e.targetSets} sets × ${e.targetReps} · rest ${restText(e.restSeconds)}" +
                                        if (e.muscles.isBlank()) "" else " · ${e.muscles.replace(",", ", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { editing = e }) { Icon(Icons.Rounded.Edit, contentDescription = "Edit ${e.name}") }
                        }
                    }
                    TextButton(onClick = {
                        editing = WorkoutExerciseEntity(dayId = plan.day.id, name = "", targetSets = 3, targetReps = "8–12", restSeconds = 90, sortOrder = 0)
                    }) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Add exercise")
                    }
                }
            }
        }
    }

    editing?.let { e ->
        ExerciseDialog(
            exercise = e,
            onDismiss = { editing = null },
            onSave = { viewModel.saveExercise(it); editing = null },
            onDelete = if (e.id != 0L) ({ viewModel.deleteExercise(e.id); editing = null }) else null
        )
    }
    renaming?.let { d ->
        NameDialog("Rename day", d.name, onDismiss = { renaming = null }) { viewModel.renameDay(d, it); renaming = null }
    }
    if (addingDay) {
        NameDialog("New day", "", onDismiss = { addingDay = false }) { viewModel.addDay(it); addingDay = false }
    }
    deletingDay?.let { d ->
        AlertDialog(
            onDismissRequest = { deletingDay = null },
            title = { Text("Delete ${d.name}?") },
            text = { Text("Its exercises are removed from your split. Workouts you already logged stay in History.") },
            confirmButton = {
                Button(
                    onClick = { viewModel.deleteDay(d.id); deletingDay = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deletingDay = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it.take(30) }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ExerciseDialog(
    exercise: WorkoutExerciseEntity,
    onDismiss: () -> Unit,
    onSave: (WorkoutExerciseEntity) -> Unit,
    onDelete: (() -> Unit)?
) {
    var name by rememberSaveable { mutableStateOf(exercise.name) }
    var sets by rememberSaveable { mutableStateOf(exercise.targetSets.toString()) }
    var reps by rememberSaveable { mutableStateOf(exercise.targetReps) }
    var rest by rememberSaveable { mutableStateOf(exercise.restSeconds.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exercise.id == 0L) "Add exercise" else "Edit exercise") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(50) }, label = { Text("Exercise") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(sets, { sets = it }, "Sets", Modifier.weight(1f), decimal = false)
                    OutlinedTextField(reps, { reps = it.take(12) }, label = { Text("Reps") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                NumberField(rest, { rest = it }, "Rest between sets", Modifier.fillMaxWidth(), decimal = false, suffix = "sec")
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Delete exercise", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        exercise.copy(
                            name = name,
                            targetSets = sets.toIntOrNull() ?: 3,
                            targetReps = reps,
                            restSeconds = rest.toIntOrNull() ?: 90
                        )
                    )
                },
                enabled = name.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ------------------------------------------------------------------------------------------------ History

@Composable
fun WorkoutHistoryScreen(onOpenSession: (Long) -> Unit, onOpenSettings: () -> Unit, viewModel: WorkoutViewModel = hiltViewModel()) {
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val bests by viewModel.personalBests.collectAsStateWithLifecycle()
    val weekSets by viewModel.weekSets.collectAsStateWithLifecycle()
    val nextSteps by viewModel.nextSteps.collectAsStateWithLifecycle()
    var showAllBests by rememberSaveable { mutableStateOf(false) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("EEE, d MMM") }

    WorkoutScaffold("History", onOpenSettings) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (sessions.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.History,
                        title = "No workouts yet",
                        description = "Start today's workout from the Today tab. Every set you log shows up here."
                    )
                }
            }
            if (weekSets.isNotEmpty()) item { WeekSetsCard(weekSets) }
            if (nextSteps.isNotEmpty()) item { NextStepsCard(nextSteps) }
            if (bests.isNotEmpty()) {
                item {
                    HabitzCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = accent)
                            Spacer(Modifier.width(8.dp))
                            Text("Personal bests", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(6.dp))
                        (if (showAllBests) bests else bests.take(6)).forEach { pb ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(pb.exercise, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "Best ${pb.heaviestText} · ${pb.totalSets} sets",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (pb.bestEstimatedOneRepMaxKg > 0) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("${WorkoutMath.formatKg(Math.round(pb.bestEstimatedOneRepMaxKg * 10) / 10.0)} kg", style = MaterialTheme.typography.titleSmall)
                                        Text("est. 1-rep max", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        if (bests.size > 6) {
                            TextButton(onClick = { showAllBests = !showAllBests }) { Text(if (showAllBests) "Show less" else "Show all ${bests.size}") }
                        }
                    }
                }
            }
            if (sessions.isNotEmpty()) item { Text("Workouts", style = MaterialTheme.typography.titleMedium) }
            items(sessions, key = { it.session.id }) { s ->
                HabitzCard(onClick = { onOpenSession(s.session.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.session.dayName, style = MaterialTheme.typography.titleMedium)
                            val date = runCatching { LocalDate.parse(s.session.dateIso).format(dateFormat) }.getOrDefault(s.session.dateIso)
                            // A workout logged afterwards by the assistant has no duration.
                            val time = when (val end = s.session.finishedAtEpochMs) {
                                null -> "in progress"
                                s.session.startedAtEpochMs -> null
                                else -> "${((end - s.session.startedAtEpochMs) / 60_000).coerceAtLeast(1)} min"
                            }
                            Text(
                                listOfNotNull(date, time, "${s.setCount} sets",
                                    if (s.volumeKg > 0) "${WorkoutMath.formatKg(Math.round(s.volumeKg).toDouble())} kg lifted" else null
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (s.session.note.isNotBlank()) Text("“${s.session.note}”", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { viewModel.deleteSession(s.session.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete ${s.session.dayName} workout")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekSetsCard(weekSets: List<MuscleSets>) {
    HabitzCard {
        Text("Sets this week", style = MaterialTheme.typography.titleMedium)
        weekSets.forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(m.muscle.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
                LinearProgressIndicator(
                    progress = { (m.done.toFloat() / m.target.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    color = accent,
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${m.done} / ${m.target}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (m.done >= m.target) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(64.dp)
                )
            }
        }
    }
}

@Composable
private fun NextStepsCard(steps: List<WorkoutMath.NextStep>) {
    val ready = steps.filter { it.kind == WorkoutMath.NextStepKind.INCREASE }
    val stuck = steps.filter { it.kind == WorkoutMath.NextStepKind.STUCK }
    HabitzCard {
        if (ready.isNotEmpty()) {
            Text("Go heavier next time", style = MaterialTheme.typography.titleMedium, color = accent)
            ready.forEach { s ->
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text(s.exercise, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(s.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (stuck.isNotEmpty()) {
            if (ready.isNotEmpty()) Spacer(Modifier.height(10.dp))
            Text("No progress lately", style = MaterialTheme.typography.titleMedium)
            Text(stuck.joinToString(", ") { it.exercise }, style = MaterialTheme.typography.bodyMedium)
            Text(stuck.first().text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ------------------------------------------------------------------------------------------------ Workout in progress

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutSessionScreen(onBack: () -> Unit, viewModel: WorkoutSessionViewModel = hiltViewModel()) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val exercises by viewModel.exercises.collectAsStateWithLifecycle()
    val rest by viewModel.rest.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var adding by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val finished = session?.finishedAtEpochMs != null

    LaunchedEffect(Unit) { viewModel.events.collect { snackbar.showSnackbar(it) } }
    BackHandler { onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                title = {
                    Column {
                        Text(session?.dayName ?: "Workout")
                        session?.let { s ->
                            val started = Instant.ofEpochMilli(s.startedAtEpochMs).atZone(ZoneId.systemDefault())
                            Text(
                                (if (finished) "Finished · " else "Started ") +
                                    started.format(DateTimeFormatter.ofPattern(if (s.finishedAtEpochMs == s.startedAtEpochMs) "EEE, d MMM" else "d MMM, HH:mm")),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (!finished) {
                        TextButton(onClick = { confirmDiscard = true }) { Text("Discard") }
                        Button(
                            onClick = { viewModel.finish(onBack) },
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            modifier = Modifier.padding(end = 8.dp)
                        ) { Text("Finish") }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            rest?.let { r -> RestBar(r.endsAtEpochMs, r.totalSeconds, r.exercise, viewModel::addRest, viewModel::skipRest, viewModel::restFinishedOnScreen) }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            session?.note?.takeIf { it.isNotBlank() }?.let { note ->
                item { HabitzCard { Text("“$note”", style = MaterialTheme.typography.bodyMedium) } }
            }
            items(exercises, key = { it.name.lowercase() }) { ex ->
                ExerciseLogCard(ex, onLog = { w, r -> viewModel.logSet(ex, w, r) }, onDeleteSet = viewModel::deleteSet)
            }
            item {
                OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add an exercise")
                }
            }
        }
    }

    if (adding) {
        NameDialog("Add an exercise", "", onDismiss = { adding = false }) { viewModel.addExercise(it); adding = false }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard this workout?") },
            text = { Text("All sets logged in it are deleted.") },
            confirmButton = {
                Button(
                    onClick = { confirmDiscard = false; viewModel.discard(onBack) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep") } }
        )
    }
}

@Composable
private fun ExerciseLogCard(ex: SessionExercise, onLog: (String, Int) -> Unit, onDeleteSet: (Long) -> Unit) {
    val lastUsed = ex.sets.lastOrNull() ?: ex.lastTime.lastOrNull()
    val lastLoad = lastUsed?.let { WorkoutMath.loadOf(it) } ?: ex.plan?.startWeight?.takeIf { it.isNotBlank() }?.let { WorkoutMath.parseLoad(it) }
    var weight by remember(ex.name, ex.sets.size, lastLoad) { mutableStateOf(lastLoad?.takeIf { it.value > 0 }?.let { WorkoutMath.formatKg(it.value) }.orEmpty()) }
    var tiles by remember(ex.name, ex.sets.size, lastLoad) { mutableStateOf(lastLoad?.unit == WorkoutMath.LoadUnit.LEVEL) }
    val setsDone = WorkoutMath.countSets(ex.sets)
    var reps by remember(ex.name, ex.sets.size) { mutableStateOf(lastUsed?.reps?.toString().orEmpty()) }
    val target = ex.plan?.targetSets
    HabitzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(ex.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                ex.plan?.let { p ->
                    Text(
                        "${p.targetSets} × ${p.targetReps} · rest ${restText(p.restSeconds)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (target != null) {
                Text(
                    "$setsDone/$target",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (setsDone >= target) accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (ex.lastTime.isNotEmpty()) {
            Text(
                "Last time: " + ex.lastTime.joinToString(", ") { WorkoutMath.setText(it) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        ex.sets.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(if (s.isDrop || (s.side == "L" && ex.sets.getOrNull(i - 1)?.setNumber == s.setNumber)) "" else "Set ${s.setNumber}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(56.dp))
                Text(WorkoutMath.setText(s), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                if (s.id in ex.recordSetIds) {
                    Icon(Icons.Rounded.EmojiEvents, contentDescription = "Personal best", tint = accent)
                }
                IconButton(onClick = { onDeleteSet(s.id) }) { Icon(Icons.Rounded.Close, contentDescription = "Delete set ${s.setNumber}") }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(weight, { weight = it }, "Weight", Modifier.weight(1f), decimal = !tiles, suffix = if (tiles) "tile" else "kg")
            NumberField(reps, { reps = it }, "Reps", Modifier.weight(0.8f), decimal = false)
            FilledTonalButton(
                onClick = {
                    val step = weight.toDoubleOrNull() ?: 0.0
                    onLog(if (tiles && step >= 1) WorkoutMath.levelText(step.toInt()) else if (step > 0) WorkoutMath.formatKg(step) else "", reps.toIntOrNull() ?: 0)
                },
                enabled = (reps.toIntOrNull() ?: 0) > 0
            ) { Text("Log") }
        }
        TextButton(onClick = { tiles = !tiles; if (tiles) weight = weight.substringBefore('.') }) {
            Text(if (tiles) "Use kg" else "Use machine tiles")
        }
    }
}

@Composable
private fun RestBar(
    endsAt: Long,
    totalSeconds: Int,
    exercise: String,
    onAdd: (Int) -> Unit,
    onSkip: () -> Unit,
    onFinished: () -> Unit
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAt) {
        while (true) {
            now = System.currentTimeMillis()
            if (now >= endsAt) { onFinished(); break }
            delay(250)
        }
    }
    val left = ((endsAt - now) / 1000L).coerceAtLeast(0).toInt()
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Timer, contentDescription = null, tint = accent)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Rest ${restText(left)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Next: $exercise", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { onAdd(-15) }) { Text("−15") }
                TextButton(onClick = { onAdd(15) }) { Text("+15") }
                TextButton(onClick = onSkip) { Text("Skip") }
            }
            LinearProgressIndicator(
                progress = { (left.toFloat() / totalSeconds.coerceAtLeast(1)).coerceIn(0f, 1f) },
                color = accent,
                strokeCap = StrokeCap.Round,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
            )
        }
    }
}
