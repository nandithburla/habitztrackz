package com.habitztrackz.app.feature.habit

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.domain.model.HabitReminder
import java.time.LocalTime

private const val NEW_REMINDER = -1

private fun notificationsEnabled(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun exactAlarmsAllowed(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

/**
 * Reminders are a main part of a habit, so they live in their own card on the habit editor
 * (not inside Advanced Settings). It also shows when notifications or exact alarms are blocked,
 * with a one-tap fix, because otherwise a reminder would silently not ring or ring late.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RemindersCard(
    reminders: List<HabitReminder>,
    onAdd: (hour: Int, minute: Int, alarm: Boolean) -> Unit,
    onUpdate: (index: Int, reminder: HabitReminder) -> Unit,
    onRemove: (index: Int) -> Unit
) {
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    var pickerFor by remember { mutableStateOf<Int?>(null) }
    var newAsAlarm by remember { mutableStateOf(false) }
    var notificationsOn by remember { mutableStateOf(notificationsEnabled(context)) }
    var exactOn by remember { mutableStateOf(exactAlarmsAllowed(context)) }
    var askedForNotifications by remember { mutableStateOf(false) }

    // Re-check after the user comes back from a system settings screen.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsOn = notificationsEnabled(context)
                exactOn = exactAlarmsAllowed(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsOn = notificationsEnabled(context)
    }

    fun openNotificationSettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedForNotifications) {
            askedForNotifications = true
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings()
        }
    }

    fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    HabitzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("Reminders & Alarm", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Choose when HabitzTrackz reminds you. Turn on \"Ring as alarm\" for a loud alarm-clock alert.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (reminders.isNotEmpty() && !notificationsOn) {
            Spacer(Modifier.height(10.dp))
            WarningRow(
                text = "Notifications are off for HabitzTrackz, so these reminders can't appear.",
                action = "Turn on",
                onAction = ::askForNotifications
            )
        }
        if (reminders.isNotEmpty() && notificationsOn && !exactOn) {
            Spacer(Modifier.height(10.dp))
            WarningRow(
                text = "Exact alarms aren't allowed, so reminders may arrive a few minutes late.",
                action = "Allow",
                onAction = ::openExactAlarmSettings
            )
        }

        Spacer(Modifier.height(12.dp))
        if (reminders.isEmpty()) {
            Text(
                "No reminders yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
        }

        reminders.forEachIndexed { idx, rem ->
            ReminderItem(
                reminder = rem,
                is24Hour = is24Hour,
                onEditTime = { pickerFor = idx },
                onChange = { onUpdate(idx, it) },
                onRemove = { onRemove(idx) }
            )
            Spacer(Modifier.height(10.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    newAsAlarm = false
                    pickerFor = NEW_REMINDER
                    if (!notificationsOn) askForNotifications()
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.AlarmAdd, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Add reminder")
            }
            OutlinedButton(
                onClick = {
                    newAsAlarm = true
                    pickerFor = NEW_REMINDER
                    if (!notificationsOn) askForNotifications()
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Alarm, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Add alarm")
            }
        }
    }

    pickerFor?.let { target ->
        val existing = reminders.getOrNull(target)
        val nextHour = LocalTime.now().plusHours(1).hour
        ReminderTimeDialog(
            title = when {
                existing != null -> "Change time"
                newAsAlarm -> "Alarm time"
                else -> "Reminder time"
            },
            initialHour = existing?.hour ?: nextHour,
            initialMinute = existing?.minute ?: 0,
            is24Hour = is24Hour,
            onConfirm = { h, m ->
                if (existing != null) onUpdate(target, existing.copy(hour = h, minute = m))
                else onAdd(h, m, newAsAlarm)
                pickerFor = null
            },
            onDismiss = { pickerFor = null }
        )
    }
}

@Composable
private fun WarningRow(text: String, action: String, onAction: () -> Unit) {
    HabitzCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.NotificationsOff, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderItem(
    reminder: HabitReminder,
    is24Hour: Boolean,
    onEditTime: () -> Unit,
    onChange: (HabitReminder) -> Unit,
    onRemove: () -> Unit
) {
    HabitzCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).clickable(onClick = onEditTime)
            ) {
                Icon(
                    if (reminder.isAlarmStyle) Icons.Rounded.Alarm else Icons.Rounded.AlarmAdd,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    HabitDayClock.formatTime(reminder.hour, reminder.minute, is24Hour),
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Rounded.Edit, contentDescription = "Change time", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = reminder.isEnabled,
                onCheckedChange = { onChange(reminder.copy(isEnabled = it)) }
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.Delete, contentDescription = "Remove reminder")
            }
        }

        SwitchRow("Ring as alarm", "Loud, alarm-clock style alert", reminder.isAlarmStyle) {
            onChange(reminder.copy(isAlarmStyle = it))
        }
        SwitchRow("Vibrate", null, reminder.vibrate) { onChange(reminder.copy(vibrate = it)) }
        SwitchRow("Ring during quiet hours", "For important habits", reminder.overrideQuietHours) {
            onChange(reminder.copy(overrideQuietHours = it))
        }

        Spacer(Modifier.height(6.dp))
        Text("Snooze", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(5, 10, 15, 30).forEach { mins ->
                FilterChip(
                    selected = reminder.snoozeMinutes == mins,
                    onClick = { onChange(reminder.copy(snoozeMinutes = mins)) },
                    label = { Text("$mins min") }
                )
            }
        }
        Text("Remind again if not done", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1 to "Once", 2 to "2 times", 3 to "3 times").forEach { (cnt, label) ->
                FilterChip(
                    selected = reminder.repeatCount == cnt,
                    onClick = { onChange(reminder.copy(repeatCount = cnt)) },
                    label = { Text(label) }
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderTimeDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    is24Hour: Boolean,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberTimePickerState(initialHour = initialHour, initialMinute = initialMinute, is24Hour = is24Hour)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onConfirm(state.hour, state.minute) }) { Text("Set") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
