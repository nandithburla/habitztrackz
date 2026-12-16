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
import com.habitztrackz.app.alarm.AlarmWallpaperBackground
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog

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
    /** A paused habit's reminders don't ring; the card says so and offers to resume. */
    habitPaused: Boolean = false,
    onResume: () -> Unit = {},
    onAdd: (hour: Int, minute: Int, alarm: Boolean) -> Unit,
    onUpdate: (index: Int, reminder: HabitReminder) -> Unit,
    onRemove: (index: Int) -> Unit
) {
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    var pickerFor by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<Int?>(null) }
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
            "Tap a reminder to change its sound, name and more.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (reminders.isNotEmpty() && habitPaused) {
            Spacer(Modifier.height(10.dp))
            WarningRow(
                text = "This habit is paused, so its reminders and alarms won't ring.",
                action = "Resume",
                onAction = onResume
            )
        }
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
            ReminderRow(
                reminder = rem,
                is24Hour = is24Hour,
                onOpen = { editing = idx },
                onToggle = { onUpdate(idx, rem.copy(isEnabled = it)) }
            )
            Spacer(Modifier.height(8.dp))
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

    editing?.let { idx ->
        reminders.getOrNull(idx)?.let { rem ->
            ReminderEditorDialog(
                initial = rem,
                habitName = habitName,
                is24Hour = is24Hour,
                onSave = { onUpdate(idx, it); editing = null },
                onDelete = { editing = null; onRemove(idx) },
                onDismiss = { editing = null }
            )
        } ?: run { editing = null }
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

/** One reminder as a single line: time, what it does, and an on/off switch. Tap to open the editor. */
@Composable
private fun ReminderRow(reminder: HabitReminder, is24Hour: Boolean, onOpen: () -> Unit, onToggle: (Boolean) -> Unit) {
    val context = LocalContext.current
    val time = HabitDayClock.formatTime(reminder.hour, reminder.minute, is24Hour)
    val summary = buildList {
        add(if (reminder.isAlarmStyle) "Alarm" else "Notification")
        if (reminder.isAlarmStyle) add(AlarmSounds.label(context, reminder.soundUri))
        if (reminder.label.isNotBlank()) add(reminder.label)
    }.joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onOpen)
            .semantics(mergeDescendants = true) { contentDescription = "Edit reminder $time" }
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (reminder.isAlarmStyle) Icons.Rounded.Alarm else Icons.Rounded.NotificationsActive,
            contentDescription = null,
            tint = if (reminder.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                time,
                style = MaterialTheme.typography.headlineSmall,
                color = if (reminder.isEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Switch(checked = reminder.isEnabled, onCheckedChange = onToggle)
    }
}

/** Full-screen editor for one reminder or alarm, laid out like a clock app: big time first, then sections. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderEditorDialog(
    initial: HabitReminder,
    habitName: String,
    is24Hour: Boolean,
    onSave: (HabitReminder) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember { mutableStateOf(initial) }
    var pickTime by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close") }
                    Text(
                        if (draft.isAlarmStyle) "Alarm" else "Reminder",
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { onSave(draft) }) { Text("Save", style = MaterialTheme.typography.titleMedium) }
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable { pickTime = true }.padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(HabitDayClock.formatTime(draft.hour, draft.minute, is24Hour), fontSize = 60.sp, fontWeight = FontWeight.Light)
                        Text("Tap to change", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    HabitzCard {
                        SwitchRow("Ring as alarm", "Full screen with sound", draft.isAlarmStyle) { draft = draft.copy(isAlarmStyle = it) }
                        SwitchRow("Vibrate", null, draft.vibrate) { draft = draft.copy(vibrate = it) }
                        SwitchRow("Ring in quiet hours", null, draft.overrideQuietHours) { draft = draft.copy(overrideQuietHours = it) }
                    }

                    if (draft.isAlarmStyle) {
                        AlarmOptions(draft, habitName) { draft = it }
                    }

                    HabitzCard {
                        Text("Snooze", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(5, 10, 15, 30).forEach { mins ->
                                FilterChip(selected = draft.snoozeMinutes == mins, onClick = { draft = draft.copy(snoozeMinutes = mins) }, label = { Text("$mins min") })
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Remind again if not done", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1 to "No", 2 to "Once more", 3 to "Twice more").forEach { (cnt, label) ->
                                FilterChip(selected = draft.repeatCount == cnt, onClick = { draft = draft.copy(repeatCount = cnt) }, label = { Text(label) })
                            }
                        }
                    }

                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Delete")
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
    if (pickTime) {
        ReminderTimeDialog(
            title = "Time",
            initialHour = draft.hour,
            initialMinute = draft.minute,
            is24Hour = is24Hour,
            onConfirm = { h, m -> draft = draft.copy(hour = h, minute = m); pickTime = false },
            onDismiss = { pickTime = false }
        )
    }
}

/** Label, sound (with volume and gentle wake-up), wallpaper and a test button for an alarm. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmOptions(reminder: HabitReminder, habitName: String, onChange: (HabitReminder) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSounds by remember { mutableStateOf(false) }
    var sample by remember { mutableStateOf<Ringtone?>(null) }
    DisposableEffect(Unit) { onDispose { sample?.stop() } }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) {
                ImageAndStorageHelper.compressAndStoreImage(context, uri, ImageAndStorageHelper.alarmWallpapersDir(context))
            }
            if (path != null) onChange(reminder.copy(wallpaper = path))
        }
    }

    HabitzCard {
        OutlinedTextField(
            value = reminder.label,
            onValueChange = { onChange(reminder.copy(label = it.take(60))) },
            label = { Text("Alarm name") },
            placeholder = { Text(habitName.ifBlank { "e.g. Time for protein!" }) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }

    HabitzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = {
                val playing = sample?.isPlaying == true
                sample?.stop()
                sample = if (playing) null else runCatching {
                    RingtoneManager.getRingtone(context, AlarmSounds.resolve(context, reminder.soundUri))?.apply {
                        audioAttributes = android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                        play()
                    }
                }.getOrNull()
            }) {
                Icon(if (sample?.isPlaying == true) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = "Play sound")
            }
            Spacer(Modifier.width(12.dp))
            Row(
                Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable { sample?.stop(); showSounds = true }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(AlarmSounds.label(context, reminder.soundUri), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1)
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Change sound", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Volume", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Slider(
                value = reminder.alarmVolume.toFloat(),
                onValueChange = { onChange(reminder.copy(alarmVolume = it.toInt())) },
                valueRange = 10f..100f,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text("${reminder.alarmVolume}%", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(44.dp))
        }
        Text("Gentle wake-up", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to "Off", 10 to "10 s", 30 to "30 s", 60 to "1 min").forEach { (secs, label) ->
                FilterChip(selected = reminder.fadeInSeconds == secs, onClick = { onChange(reminder.copy(fadeInSeconds = secs)) }, label = { Text(label) })
            }
        }
    }

    HabitzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Alarm wallpaper", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Box(Modifier.size(width = 54.dp, height = 90.dp).clip(RoundedCornerShape(12.dp)).border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(12.dp))) {
                AlarmWallpaperBackground(reminder.wallpaper) {}
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AlarmWallpapers.builtIns.forEach { g ->
                val value = AlarmWallpapers.builtInValue(g.id)
                val selected = reminder.wallpaper == value || (reminder.wallpaper == null && g == AlarmWallpapers.default)
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(Brush.linearGradient(g.colors))
                        .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        .clickable { onChange(reminder.copy(wallpaper = value)) }
                        .semantics { contentDescription = "${g.name} wallpaper" }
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
    }

    OutlinedButton(
        onClick = {
            sample?.stop()
            if (AlarmRingingService.preview(context, reminder, habitName)) {
                runCatching {
                    context.startActivity(Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        },
        modifier = Modifier.fillMaxWidth().height(50.dp)
    ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text("Test alarm")
    }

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
