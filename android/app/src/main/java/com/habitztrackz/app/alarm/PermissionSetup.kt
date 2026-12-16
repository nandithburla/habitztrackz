package com.habitztrackz.app.alarm

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.habitztrackz.app.core.components.HabitzCard

/** One thing the phone must allow for reminders and full-screen alarms to work. */
data class PermissionItem(
    val key: String,
    val title: String,
    val why: String,
    val granted: Boolean,
    val optional: Boolean = false
)

/**
 * All permissions in one place, asked once when the app opens (never again on its own).
 * Anything left off can be fixed later in Settings › Notifications & quiet hours.
 */
object PermissionSetup {
    private const val PREFS = "permission_setup"
    private const val KEY_ASKED = "asked_v1"

    fun items(context: Context): List<PermissionItem> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(
                PermissionItem(
                    "notifications", "Notifications", "So reminders and alarms can appear.",
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                )
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(
                PermissionItem(
                    "exact", "Alarms & reminders", "So they ring at the exact minute.",
                    context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: true
                )
            )
        }
        if (AlarmPermissions.isXiaomi) {
            val windows = AlarmPermissions.xiaomiBackgroundWindowsAllowed(context)
            val lock = AlarmPermissions.xiaomiLockScreenAllowed(context)
            if (windows != null || lock != null) {
                add(
                    PermissionItem(
                        "xiaomi", "Lock screen & pop-ups (Xiaomi)",
                        "Turn on \"Show on Lock screen\" and \"Open new windows while running in the background\". " +
                            "Xiaomi needs these before a full-screen alarm can show.",
                        windows != false && lock != false
                    )
                )
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            add(
                PermissionItem(
                    "fullscreen", "Full-screen alarms", "So an alarm wakes the phone and fills the lock screen.",
                    AlarmPermissions.fullScreenAllowed(context)
                )
            )
        }
        add(
            PermissionItem(
                "overlay", "Show over other apps", "So the alarm is full screen even while you're using the phone.",
                AlarmPermissions.overlayAllowed(context), optional = true
            )
        )
    }

    fun anythingMissing(context: Context) = items(context).any { !it.granted }

    fun wasAsked(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ASKED, false)

    fun markAsked(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ASKED, true).apply()
    }

    /** Opens the right system page for [key] (notifications are requested in-app instead). */
    fun open(context: Context, key: String) {
        when (key) {
            "exact" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                start(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
            }
            "xiaomi" -> AlarmPermissions.openXiaomiPermissions(context)
            "fullscreen" -> AlarmPermissions.openFullScreenSettings(context)
            "overlay" -> AlarmPermissions.openOverlaySettings(context)
            "notifications" -> start(
                context,
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        }
    }

    private fun start(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/** The checklist: each row shows a tick when allowed or a button that opens the exact setting. Re-checks on return. */
@Composable
fun PermissionChecklist(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var items by remember { mutableStateOf(PermissionSetup.items(context)) }
    var askedNotifications by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) items = PermissionSetup.items(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        items = PermissionSetup.items(context)
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEachIndexed { i, item ->
            HabitzCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${i + 1}. ${item.title}" + if (item.optional) " (optional)" else "",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(item.why, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(10.dp))
                    if (item.granted) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = "${item.title} allowed",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    } else {
                        FilledTonalButton(onClick = {
                            if (item.key == "notifications" && !askedNotifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                askedNotifications = true
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                PermissionSetup.open(context, item.key)
                            }
                        }) { Text("Allow") }
                    }
                }
            }
        }
    }
}

/** Shown once, when the app opens, if anything is still off. "Done" or "Later" never brings it back on its own. */
@Composable
fun PermissionSetupDialog(onFinish: () -> Unit) {
    Dialog(onDismissRequest = onFinish, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                Spacer(Modifier.height(24.dp))
                Icon(Icons.Rounded.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(12.dp))
                Text("Set up reminders & alarms", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Allow these once so your alarms ring on time and fill the screen, even when the phone is locked.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(18.dp))
                PermissionChecklist()
                Spacer(Modifier.height(18.dp))
                Button(onClick = onFinish, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Done") }
                TextButton(onClick = onFinish, modifier = Modifier.fillMaxWidth()) { Text("Later") }
                Text(
                    "You can change these any time in Settings › Notifications & quiet hours.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}
