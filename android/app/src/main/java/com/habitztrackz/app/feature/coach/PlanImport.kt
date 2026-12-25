package com.habitztrackz.app.feature.coach

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.core.apps.ToolReminderScheduler
import com.habitztrackz.app.core.apps.ToolSettings
import com.habitztrackz.app.data.coach.CoachPlan
import com.habitztrackz.app.data.coach.CoachRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class PlanImportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coach: CoachRepository,
    private val settings: ToolSettings,
    private val scheduler: ToolReminderScheduler
) : ViewModel() {
    private val _pending = MutableStateFlow<CoachPlan?>(null)
    /** The plan that was read and waits for the user's choice. */
    val pending: StateFlow<CoachPlan?> = _pending
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun read(uri: Uri) = viewModelScope.launch {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readNBytesCompat(CoachPlan.MAX_CHARS * 4) }
                coach.parsePlan(bytes.toString(Charsets.UTF_8))
            }
        }
        result.onSuccess { _pending.value = it }
            .onFailure { _messages.send((it as? IllegalArgumentException)?.message ?: "This file couldn't be read.") }
    }

    fun cancel() { _pending.value = null }

    fun apply(targets: Boolean, split: Boolean, habits: Boolean) {
        val plan = _pending.value ?: return
        _pending.value = null
        viewModelScope.launch {
            runCatching { coach.applyPlan(plan, targets, split, habits) }
                .onSuccess {
                    if (targets && plan.nutrition != null) {
                        settings.foodRemindersOn = true
                        scheduler.scheduleFoodChecks()
                    }
                    _messages.send("Your plan is ready.")
                }
                .onFailure { _messages.send("Something went wrong. Your plan was not changed.") }
        }
    }

    /** At most [limit] bytes, so a huge file can't fill the memory (InputStream.readNBytes needs Android 13). */
    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() <= limit) {
            val n = read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}

/** Returns a function that opens the file picker; the rest (reading, choosing parts, applying) happens here. */
@Composable
fun rememberPlanImporter(onMessage: suspend (String) -> Unit, viewModel: PlanImportViewModel = hiltViewModel()): () -> Unit {
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { viewModel.read(it) } }
    LaunchedEffect(Unit) { viewModel.messages.collect { onMessage(it) } }
    pending?.let { PlanDialog(it, onApply = viewModel::apply, onDismiss = viewModel::cancel) }
    return {
        try {
            // Phones label .json files differently, so every file can be picked and the content is checked.
            picker.launch(arrayOf("*/*"))
        } catch (e: ActivityNotFoundException) {
            // No file picker on this device.
        }
    }
}

@Composable
fun PlanDialog(plan: CoachPlan, onApply: (Boolean, Boolean, Boolean) -> Unit, onDismiss: () -> Unit) {
    val hasSplit = !plan.workout?.days.isNullOrEmpty()
    var targets by remember(plan) { mutableStateOf(plan.nutrition != null) }
    var split by remember(plan) { mutableStateOf(hasSplit) }
    var habits by remember(plan) { mutableStateOf(plan.habits.isNotEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Use this plan?") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                plan.nutrition?.let { n ->
                    PartRow(
                        "Food targets", "%,d kcal and %d g protein a day".format(n.calories, n.proteinG) + if (n.shake != null) ", with your daily shake" else "",
                        targets
                    ) { targets = it }
                }
                if (hasSplit) {
                    PartRow(
                        "Workout split", plan.workout!!.days.joinToString(" · ") { it.name } + ". Replaces your split; logged workouts stay.", split
                    ) { split = it }
                }
                if (plan.habits.isNotEmpty()) {
                    PartRow(if (plan.habits.size == 1) "1 habit" else "${plan.habits.size} habits", plan.habits.joinToString(", ") { it.name } + ". Ones you already have are not added again.", habits) { habits = it }
                }
            }
        },
        confirmButton = { Button(onClick = { onApply(targets, split, habits) }, enabled = targets || split || habits) { Text("Use plan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun PartRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
