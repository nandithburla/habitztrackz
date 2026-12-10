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
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.rememberCoroutineScope
import android.app.Activity
import android.app.NotificationManager
import android.media.Ringtone
import android.media.RingtoneManager
import androidx.activity.result.PickVisualMediaRequest
import com.habitztrackz.app.alarm.AlarmActivity
import com.habitztrackz.app.alarm.AlarmRingingService
import com.habitztrackz.app.alarm.AlarmSounds
import com.habitztrackz.app.alarm.AlarmWallpapers
import com.habitztrackz.app.core.util.ImageAndStorageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

/** Android 14+: full-screen alarms can be turned off per app. */
private fun fullScreenAlarmsAllowed(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
        context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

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
    habitName: String = "",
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
    var fullScreenOn by remember { mutableStateOf(fullScreenAlarmsAllowed(context)) }
    var askedForNotifications by remember { mutableStateOf(false) }

    // Re-check after the user comes back from a system settings screen.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsOn = notificationsEnabled(context)
                exactOn = exactAlarmsAllowed(context)
                fullScreenOn = fullScreenAlarmsAllowed(context)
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

        if (reminders.any { it.isAlarmStyle } && notificationsOn && !fullScreenOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Spacer(Modifier.height(10.dp))
            WarningRow(
                text = "Full-screen alarms are off, so alarms show as a notification instead of the alarm screen.",
                action = "Allow",
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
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
                habitName = habitName,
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
    habitName: String,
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

        SwitchRow("Ring as alarm", "Full-screen alarm with sound until you answer", reminder.isAlarmStyle) {
            onChange(reminder.copy(isAlarmStyle = it))
        }
        if (reminder.isAlarmStyle) {
            AlarmOptions(reminder, habitName, onChange)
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

/** Label, sound, wallpaper and a test button for an alarm-style reminder. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmOptions(reminder: HabitReminder, habitName: String, onChange: (HabitReminder) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSounds by remember { mutableStateOf(false) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) {
                ImageAndStorageHelper.compressAndStoreImage(context, uri, ImageAndStorageHelper.alarmWallpapersDir(context))
            }
            if (path != null) onChange(reminder.copy(wallpaper = path))
        }
    }

    Spacer(Modifier.height(6.dp))
    OutlinedTextField(
        value = reminder.label,
        onValueChange = { onChange(reminder.copy(label = it.take(60))) },
        label = { Text("Alarm label") },
        placeholder = { Text(habitName.ifBlank { "e.g. Time for protein!" }) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { showSounds = true }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("Alarm sound", style = MaterialTheme.typography.bodyLarge)
            Text(AlarmSounds.label(context, reminder.soundUri), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("Change", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }

    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Wallpaper, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text("Alarm screen wallpaper · ${AlarmWallpapers.label(reminder.wallpaper)}", style = MaterialTheme.typography.bodyLarge)
    }
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AlarmWallpapers.builtIns.forEach { g ->
            val value = AlarmWallpapers.builtInValue(g.id)
            val selected = reminder.wallpaper == value || (reminder.wallpaper == null && g == AlarmWallpapers.default)
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(Brush.linearGradient(g.colors))
                    .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    .clickable { onChange(reminder.copy(wallpaper = value)) }
            )
        }
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .border(if (AlarmWallpapers.isPhoto(reminder.wallpaper)) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape)
                .clickable { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Choose a photo", tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }

    Spacer(Modifier.height(10.dp))
    OutlinedButton(
        onClick = {
            if (AlarmRingingService.preview(context, reminder, habitName)) {
                runCatching {
                    context.startActivity(Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text("Test alarm")
    }
    Spacer(Modifier.height(6.dp))

    if (showSounds) {
        AlarmSoundDialog(
            current = reminder.soundUri,
            onPick = { onChange(reminder.copy(soundUri = it)) },
            onDismiss = { showSounds = false }
        )
    }
}

/** Default alarm, the built-in sounds, a phone ringtone, or the user's own audio file. Tapping plays a sample. */
@Composable
private fun AlarmSoundDialog(current: String?, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var playing by remember { mutableStateOf<Ringtone?>(null) }
    fun play(value: String?) {
        playing?.stop()
        playing = runCatching {
            RingtoneManager.getRingtone(context, AlarmSounds.resolve(context, value))?.apply {
                audioAttributes = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                play()
            }
        }.getOrNull()
    }
    fun choose(value: String?) {
        onPick(value)
        play(value)
    }
    DisposableEffect(Unit) { onDispose { playing?.stop() } }

    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            if (uri != null) choose(uri.toString())
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            // Keep access to the file after the phone restarts.
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            choose(uri.toString())
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Alarm sound") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                SoundRow("Default alarm", "Your phone's alarm sound", current.isNullOrBlank()) { choose(null) }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("HabitzTrackz sounds", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(vertical = 4.dp))
                AlarmSounds.builtIns.forEach { s ->
                    val value = AlarmSounds.builtInValue(s.id)
                    SoundRow(s.name, null, current == value) { choose(value) }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                val custom = !current.isNullOrBlank() && !AlarmSounds.isBuiltIn(current)
                if (custom) SoundRow(AlarmSounds.label(context, current), "Selected", true) { play(current) }
                TextButton(onClick = {
                    playing?.stop()
                    val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alarm sound")
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, if (custom) Uri.parse(current) else null)
                    runCatching { ringtonePicker.launch(intent) }
                }) { Text("Phone ringtones…") }
                TextButton(onClick = {
                    playing?.stop()
                    runCatching { filePicker.launch(arrayOf("audio/*")) }
                }) { Text("Choose your own audio file…") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun SoundRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
