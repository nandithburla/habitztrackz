package com.habitztrackz.app.feature.habit

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.habitztrackz.app.core.components.HabitVisualCatalog
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.core.util.ImageAndStorageHelper
import com.habitztrackz.app.domain.model.HabitPriority
import com.habitztrackz.app.domain.model.HabitType
import com.habitztrackz.app.domain.model.ScheduleType
import com.habitztrackz.app.domain.model.SkipBehavior
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateEditHabitScreen(
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    viewModel: CreateEditHabitViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showAdvanced by remember { mutableStateOf(false) }
    var newRemHour by remember { mutableIntStateOf(9) }
    var newRemMinute by remember { mutableIntStateOf(0) }
    var specificDateInput by remember { mutableStateOf(LocalDate.now().toString()) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val savedPath = ImageAndStorageHelper.compressAndStoreImage(
                context,
                uri,
                ImageAndStorageHelper.habitImagesDir(context)
            )
            viewModel.update { it.copy(customImagePath = savedPath) }
        }
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission granted or denied gracefully */ }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isEditing) "Edit Habit" else "New Habit") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { viewModel.saveHabit(onSaved) }) {
                        Text("Save", style = MaterialTheme.typography.labelLarge)
                    }
                }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!state.validationError.isNullOrBlank()) {
                HabitzCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                    Text(
                        text = state.validationError!!,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // Essentials Card
            HabitzCard {
                Text("Basics", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.name,
                    onValueChange = { v -> viewModel.update { it.copy(name = v) } },
                    label = { Text("Habit Name *") },
                    placeholder = { Text("e.g. Drink Water, Read 20 mins, No Sugar") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.description,
                    onValueChange = { v -> viewModel.update { it.copy(description = v) } },
                    label = { Text("Description / Cue (optional)") },
                    placeholder = { Text("Why this habit matters or when you'll do it") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Text("Habit Type", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HabitType.entries.forEach { type ->
                        FilterChip(
                            selected = state.type == type,
                            onClick = {
                                viewModel.update {
                                    it.copy(
                                        type = type,
                                        unit = if (type == HabitType.DURATION && it.unit.isBlank()) "min" else it.unit
                                    )
                                }
                            },
                            label = { Text(type.displayName) }
                        )
                    }
                }

                if (state.type == HabitType.NUMERICAL || state.type == HabitType.DURATION || state.type == HabitType.LIMIT) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = state.targetValueText,
                            onValueChange = { v -> viewModel.update { it.copy(targetValueText = v) } },
                            label = {
                                Text(
                                    when (state.type) {
                                        HabitType.DURATION -> "Target (minutes)"
                                        HabitType.LIMIT -> "Maximum Limit"
                                        else -> "Daily Target"
                                    }
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = state.unit,
                            onValueChange = { v -> viewModel.update { it.copy(unit = v) } },
                            label = { Text("Unit") },
                            placeholder = { Text(if (state.type == HabitType.DURATION) "min" else "cups, km, pages") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Organization & Appearance
            HabitzCard {
                Text("Category, Icon & Colour", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HabitVisualCatalog.categories.forEach { cat ->
                        FilterChip(
                            selected = state.category == cat,
                            onClick = { viewModel.update { it.copy(category = cat) } },
                            label = { Text(cat) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.groupName,
                    onValueChange = { v -> viewModel.update { it.copy(groupName = v) } },
                    label = { Text("Group / Folder (optional)") },
                    placeholder = { Text("e.g. Morning Routine, Deep Work") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Text("Icon", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HabitVisualCatalog.icons.forEach { (key, vec) ->
                        val selected = state.iconName == key
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) Color(state.colorHex).copy(alpha = 0.2f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    width = if (selected) 2.dp else 0.dp,
                                    color = if (selected) Color(state.colorHex) else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { viewModel.update { it.copy(iconName = key) } },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(vec, contentDescription = key, tint = if (selected) Color(state.colorHex) else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Accent Colour", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HabitVisualCatalog.colors.forEach { hex ->
                        val selected = state.colorHex == hex
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (selected) 3.dp else 0.dp,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { viewModel.update { it.copy(colorHex = hex) } }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { imagePicker.launch("image/*") }) {
                        Icon(Icons.Rounded.Image, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.customImagePath == null) "Add Custom Image" else "Change Image")
                    }
                    if (state.customImagePath != null && File(state.customImagePath!!).exists()) {
                        AsyncImage(
                            model = File(state.customImagePath!!),
                            contentDescription = "Habit image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                        )
                        TextButton(onClick = { viewModel.update { it.copy(customImagePath = null) } }) {
                            Text("Remove")
                        }
                    }
                }
            }

            // Schedule & Priority Card
            HabitzCard {
                Text("Schedule & Priority", style = MaterialTheme.typography.titleMedium)
                if (state.isEditing) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Schedule or target edits apply starting ${state.effectiveFromDate} so historical records remain accurate.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ScheduleType.entries.forEach { sched ->
                        FilterChip(
                            selected = state.scheduleType == sched,
                            onClick = { viewModel.update { it.copy(scheduleType = sched) } },
                            label = { Text(sched.displayName) }
                        )
                    }
                }

                when (state.scheduleType) {
                    ScheduleType.DAILY -> Unit
                    ScheduleType.WEEKDAYS -> {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            DayOfWeek.entries.forEach { dow ->
                                val picked = state.selectedWeekdays.contains(dow)
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (picked) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                        .clickable {
                                            val next = state.selectedWeekdays.toMutableSet()
                                            if (picked) next.remove(dow) else next.add(dow)
                                            viewModel.update { it.copy(selectedWeekdays = next) }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = dow.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                                        color = if (picked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                    ScheduleType.WEEKLY_FREQUENCY -> {
                        Spacer(Modifier.height(10.dp))
                        Text("Times per week: ${state.weeklyTargetCount}", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (1..7).forEach { count ->
                                FilterChip(
                                    selected = state.weeklyTargetCount == count,
                                    onClick = { viewModel.update { it.copy(weeklyTargetCount = count) } },
                                    label = { Text("$count") }
                                )
                            }
                        }
                    }
                    ScheduleType.REPEAT_INTERVAL -> {
                        Spacer(Modifier.height(10.dp))
                        Text("Repeat every ${state.intervalDays} days", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2, 3, 4, 5, 7, 14).forEach { days ->
                                FilterChip(
                                    selected = state.intervalDays == days,
                                    onClick = { viewModel.update { it.copy(intervalDays = days) } },
                                    label = { Text("${days}d") }
                                )
                            }
                        }
                    }
                    ScheduleType.SPECIFIC_DATES -> {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = specificDateInput,
                                onValueChange = { specificDateInput = it },
                                label = { Text("YYYY-MM-DD") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = {
                                runCatching { LocalDate.parse(specificDateInput.trim()) }.onSuccess { d ->
                                    viewModel.update { it.copy(specificDates = it.specificDates + d) }
                                }
                            }) {
                                Text("Add")
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.specificDates.sorted().forEach { date ->
                                FilterChip(
                                    selected = true,
                                    onClick = { viewModel.update { it.copy(specificDates = it.specificDates - date) } },
                                    label = { Text("$date ×") }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Priority", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HabitPriority.entries.forEach { p ->
                        FilterChip(
                            selected = state.priority == p,
                            onClick = { viewModel.update { it.copy(priority = p) } },
                            label = { Text(p.label) }
                        )
                    }
                }
            }

            // Expandable Advanced Settings
            HabitzCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Advanced Settings", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Reminders, streak skip rules, snooze, pause & progress behavior",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = "Toggle advanced settings"
                    )
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(
                        modifier = Modifier.padding(top = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Skip Behaviour", style = MaterialTheme.typography.titleSmall)
                        SkipBehavior.entries.forEach { sb ->
                            FilterChip(
                                selected = state.skipBehavior == sb,
                                onClick = { viewModel.update { it.copy(skipBehavior = sb) } },
                                label = { Text("${sb.displayName}: ${sb.description}") }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto-complete at 100%", style = MaterialTheme.typography.titleSmall)
                                Text("Automatically mark complete when target is reached.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = state.autoComplete, onCheckedChange = { v -> viewModel.update { it.copy(autoComplete = v) } })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Retain above-target progress", style = MaterialTheme.typography.titleSmall)
                                Text("Allow logging beyond 100% (e.g. 12/10 pages).", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = state.retainAboveTarget, onCheckedChange = { v -> viewModel.update { it.copy(retainAboveTarget = v) } })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Pause habit", style = MaterialTheme.typography.titleSmall)
                                Text("Temporarily pause without breaking your streak.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = state.isPaused, onCheckedChange = { v -> viewModel.update { it.copy(isPaused = v) } })
                        }

                        // Multiple Reminders Builder
                        Text("Reminders (${state.reminders.size})", style = MaterialTheme.typography.titleSmall)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = newRemHour.toString(),
                                onValueChange = { v -> v.toIntOrNull()?.let { newRemHour = it.coerceIn(0, 23) } },
                                label = { Text("Hour (0-23)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = newRemMinute.toString(),
                                onValueChange = { v -> v.toIntOrNull()?.let { newRemMinute = it.coerceIn(0, 59) } },
                                label = { Text("Min (0-59)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                viewModel.addReminder(newRemHour, newRemMinute)
                            }) {
                                Icon(Icons.Rounded.AlarmAdd, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Add")
                            }
                        }

                        state.reminders.forEachIndexed { idx, rem ->
                            HabitzCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = HabitDayClock.formatTime(rem.hour, rem.minute, false),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    IconButton(onClick = { viewModel.removeReminder(idx) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Remove reminder")
                                    }
                                }
                                Text("Snooze duration", style = MaterialTheme.typography.labelSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(5, 10, 15, 30).forEach { mins ->
                                        FilterChip(
                                            selected = rem.snoozeMinutes == mins,
                                            onClick = { viewModel.updateReminder(idx, rem.copy(snoozeMinutes = mins)) },
                                            label = { Text("${mins}m") }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Alarm-style alert", style = MaterialTheme.typography.bodyMedium)
                                    Switch(
                                        checked = rem.isAlarmStyle,
                                        onCheckedChange = { viewModel.updateReminder(idx, rem.copy(isAlarmStyle = it)) }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Override quiet hours (Important)", style = MaterialTheme.typography.bodyMedium)
                                    Switch(
                                        checked = rem.overrideQuietHours,
                                        onCheckedChange = { viewModel.updateReminder(idx, rem.copy(overrideQuietHours = it)) }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Vibrate", style = MaterialTheme.typography.bodyMedium)
                                    Switch(
                                        checked = rem.vibrate,
                                        onCheckedChange = { viewModel.updateReminder(idx, rem.copy(vibrate = it)) }
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Repeats:", style = MaterialTheme.typography.bodyMedium)
                                    listOf(1, 2, 3).forEach { cnt ->
                                        FilterChip(
                                            selected = rem.repeatCount == cnt,
                                            onClick = { viewModel.updateReminder(idx, rem.copy(repeatCount = cnt)) },
                                            label = { Text("${cnt}x") }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = { viewModel.saveHabit(onSaved) },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (state.isEditing) "Save Changes" else "Create Habit")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
