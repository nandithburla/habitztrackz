package com.habitztrackz.app.feature.update

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.update.DownloadState
import com.habitztrackz.app.core.update.InstallState
import com.habitztrackz.app.core.update.ReleaseInfo
import com.habitztrackz.app.core.update.UpdateCheckResult
import java.text.DateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------------------------
// Root-level dialog (shown over any screen after a startup check finds a new version)
// ---------------------------------------------------------------------------------------------

@Composable
fun UpdatePromptHost(viewModel: AppUpdateViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }

    val prompt = state.prompt
    if (prompt != null) {
        UpdateAvailableDialog(
            release = prompt.release,
            mandatory = prompt.mandatory,
            download = state.download,
            install = state.install,
            onUpdate = { viewModel.update(prompt.release) },
            onLater = { viewModel.later(prompt.release) },
            onClose = { viewModel.closePrompt() },
            onAllowInstalls = viewModel::openInstallPermissionSettings
        )
    }

    InstallResultDialog(state.install, onDismiss = viewModel::clearInstallMessage)
}

@Composable
fun UpdateAvailableDialog(
    release: ReleaseInfo,
    mandatory: Boolean,
    download: DownloadState,
    install: InstallState,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    onClose: () -> Unit,
    onAllowInstalls: () -> Unit
) {
    val busy = download is DownloadState.Downloading || download is DownloadState.Verifying
    AlertDialog(
        onDismissRequest = { if (!mandatory && !busy) onClose() },
        properties = DialogProperties(dismissOnClickOutside = !mandatory && !busy, dismissOnBackPress = !busy),
        icon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null) },
        title = { Text(if (mandatory) "Required update: v${release.versionName}" else "Update available: v${release.versionName}") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("Released ${release.releaseDate} · ${formatBytes(release.apkSizeBytes)}", style = MaterialTheme.typography.labelMedium)
                if (mandatory) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "This version is required to keep social challenges and updates working. Your habits stay on this device and keep working offline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(8.dp))
                ReleaseNotesContent(release)
                Spacer(Modifier.height(10.dp))
                DownloadStatusContent(download, install, onAllowInstalls)
            }
        },
        confirmButton = {
            Button(onClick = onUpdate, enabled = !busy) {
                Text(
                    when (download) {
                        is DownloadState.Failed -> if (download.canResume) "Resume" else "Retry"
                        is DownloadState.Verified -> "Install"
                        else -> "Update"
                    }
                )
            }
        },
        dismissButton = {
            if (!busy) {
                if (mandatory) TextButton(onClick = onClose) { Text("Not now") }
                else TextButton(onClick = onLater) { Text("Later") }
            }
        }
    )
}

@Composable
private fun InstallResultDialog(install: InstallState, onDismiss: () -> Unit) {
    val (title, body) = when (install) {
        is InstallState.Completed -> "Update installed" to "HabitzTrackz was updated to v${install.versionName}. Your habits, history, journal and settings were kept."
        is InstallState.Cancelled -> "Update not installed" to install.message
        is InstallState.Failed -> "Update failed" to install.message
        else -> return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } }
    )
}

@Composable
private fun ReleaseNotesContent(release: ReleaseInfo) {
    val notes = release.notes
    if (notes.summary.isNotBlank()) {
        Text(notes.summary, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
    }
    NotesSection("What's new", notes.whatsNew)
    NotesSection("Bug fixes", notes.bugFixes)
    NotesSection("Security improvements", notes.security)
}

@Composable
private fun NotesSection(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    items.take(30).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun DownloadStatusContent(download: DownloadState, install: InstallState, onAllowInstalls: () -> Unit) {
    when (download) {
        is DownloadState.Downloading -> {
            LinearProgressIndicator(progress = { download.progress }, modifier = Modifier.fillMaxWidth())
            Text(
                "Downloading… ${(download.progress * 100).toInt()}% (${formatBytes(download.downloadedBytes)} of ${formatBytes(download.totalBytes)})",
                style = MaterialTheme.typography.labelSmall
            )
        }
        is DownloadState.Verifying -> {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text("Verifying checksum, package and signing certificate…", style = MaterialTheme.typography.labelSmall)
        }
        is DownloadState.Verified -> Text(
            "Verified: official HabitzTrackz signature. Android will ask you to confirm the installation.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        is DownloadState.Failed -> Text(download.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        DownloadState.Idle -> Unit
    }
    when (install) {
        InstallState.NeedsInstallPermission -> {
            Spacer(Modifier.height(6.dp))
            Text(
                "Android needs your permission for HabitzTrackz to install its own updates. Allow it, then come back here.",
                style = MaterialTheme.typography.labelSmall
            )
            OutlinedButton(onClick = onAllowInstalls) { Text("Allow installs from HabitzTrackz") }
        }
        InstallState.WaitingForUser -> Text("Waiting for you to confirm in Android's installer…", style = MaterialTheme.typography.labelSmall)
        else -> Unit
    }
}

// ---------------------------------------------------------------------------------------------
// Settings › About › Check for updates
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutUpdatesScreen(
    onBack: () -> Unit,
    viewModel: AppUpdateViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About & updates") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HabitzCard {
                Text("HabitzTrackz", style = MaterialTheme.typography.titleLarge)
                InfoRow("Installed version", "v${state.installedVersionName} (${state.installedVersionCode})")
                InfoRow("Latest available", state.latestKnown?.let { "v${it.versionName} (${it.versionCode}) · ${it.releaseDate}" } ?: "Unknown")
                InfoRow("Last checked", if (state.lastCheckedAtEpochMs > 0) formatTime(state.lastCheckedAtEpochMs) else "Never")
                InfoRow("Status", statusText(state))
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Check for updates when the app starts", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = state.checkOnStartup, onCheckedChange = viewModel::setCheckOnStartup)
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = viewModel::checkNow,
                    enabled = state.isConfigured && !state.isChecking,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (state.isChecking) "Checking…" else "Check for updates") }
            }

            val result = state.result
            if (result is UpdateCheckResult.Available) {
                HabitzCard {
                    Text("New version v${result.release.versionName}", style = MaterialTheme.typography.titleMedium)
                    Text("Released ${result.release.releaseDate} · ${formatBytes(result.release.apkSizeBytes)}", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(8.dp))
                    ReleaseNotesContent(result.release)
                    DownloadStatusContent(state.download, state.install, viewModel::openInstallPermissionSettings)
                    Spacer(Modifier.height(8.dp))
                    val busy = state.download is DownloadState.Downloading || state.download is DownloadState.Verifying
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.update(result.release) }, enabled = !busy) {
                            Text(if (state.download is DownloadState.Verified) "Install" else "Update")
                        }
                        if (state.download is DownloadState.Downloading) {
                            OutlinedButton(onClick = viewModel::cancelDownload) { Text("Cancel") }
                        }
                    }
                }
            }
            if (result is UpdateCheckResult.Incompatible) {
                HabitzCard(containerColor = MaterialTheme.colorScheme.errorContainer) { Text(result.reason) }
            }

            if (state.history.isNotEmpty()) {
                Text("Release history", style = MaterialTheme.typography.titleMedium)
                state.history.forEach { ReleaseHistoryItem(it, installed = it.versionCode == state.installedVersionCode) }
            }

            HabitzCard {
                Text("How updates are verified", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Updates are downloaded only from the official GitHub release over HTTPS. Before Android's installer opens, HabitzTrackz checks the file's SHA-256 checksum, its package name and version, and that it is signed with the same certificate as this app. Nothing installs without your confirmation, and your data stays on this device.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (state.trustedCertFingerprint.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Trusted signing certificate (SHA-256):", style = MaterialTheme.typography.labelSmall)
                    Text(state.trustedCertFingerprint.chunked(2).joinToString(":").uppercase(Locale.ROOT), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }

    InstallResultDialog(state.install, onDismiss = viewModel::clearInstallMessage)
}

@Composable
private fun ReleaseHistoryItem(release: ReleaseInfo, installed: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    HabitzCard {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text("v${release.versionName}${if (installed) " · installed" else ""}", style = MaterialTheme.typography.titleSmall)
                Text(release.releaseDate, style = MaterialTheme.typography.labelSmall)
            }
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = if (expanded) "Collapse" else "Expand")
        }
        if (expanded) {
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            ReleaseNotesContent(release)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.padding(horizontal = 8.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun statusText(state: AppUpdateUiState): String = when {
    !state.isConfigured -> "Update checks are not configured in this build"
    state.isChecking -> "Checking…"
    else -> when (val r = state.result) {
        UpdateCheckResult.UpToDate -> "You're up to date"
        is UpdateCheckResult.Available -> "Update available"
        is UpdateCheckResult.Incompatible -> "Update not compatible with this device"
        is UpdateCheckResult.Failed -> r.message
        UpdateCheckResult.NotConfigured -> "Update checks are not configured in this build"
        null -> state.lastOutcome.ifBlank { "Not checked yet" }
    }
}

private fun formatTime(epochMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs))

internal fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "—"
    bytes < 1024 * 1024 -> String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
    else -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
}
