package com.habitztrackz.app.feature.assistant

import androidx.compose.runtime.mutableIntStateOf
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.domain.model.HabitReminder
import kotlinx.coroutines.launch
import java.util.Locale

private val SUGGESTIONS = listOf(
    "Create a new habit",
    "Remind me to drink water at 8 AM",
    "Add a gym habit on Monday, Wednesday and Friday at 6 PM",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantScreen(
    onBack: () -> Unit,
    onOpenHabit: (Long) -> Unit,
    onEditHabit: (Long) -> Unit,
    viewModel: AssistantViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showVoices by rememberSaveable { mutableStateOf(false) }

    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (spoken.isNullOrBlank()) viewModel.voiceInputCancelled() else viewModel.send(spoken, fromVoice = true)
    }

    fun listen() {
        viewModel.interrupt()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to HabitzTrackz")
        try {
            speechLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            viewModel.voiceInputCancelled()
            scope.launch { snackbar.showSnackbar("Voice input isn't available on this phone. Please type instead.") }
        }
    }

    LaunchedEffect(Unit) { viewModel.listenAgain.collect { listen() } }
    LaunchedEffect(state.items.size, state.sending) {
        val count = state.items.size + if (state.sending) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Assistant") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (state.consentGiven == true) {
                        IconButton(onClick = { viewModel.setSpeakReplies(!state.speakReplies) }) {
                            Icon(
                                if (state.speakReplies) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = if (state.speakReplies) "Stop reading replies aloud" else "Read replies aloud"
                            )
                        }
                        IconButton(onClick = { viewModel.loadVoices(); showVoices = true }) {
                            Icon(Icons.Rounded.RecordVoiceOver, contentDescription = "Choose voice")
                        }
                        IconButton(onClick = viewModel::newConversation, enabled = state.items.isNotEmpty()) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "New conversation")
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { pad ->
        if (showVoices) {
            VoiceDialog(
                voices = state.voices,
                selected = state.selectedVoice,
                onSelect = viewModel::chooseVoice,
                onDismiss = { viewModel.interrupt(); showVoices = false }
            )
        }
        when (state.consentGiven) {
            null -> Box(Modifier.fillMaxSize().padding(pad))
            false -> ConsentCard(Modifier.padding(pad), onAgree = viewModel::giveConsent, onDecline = onBack)
            true -> Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.items.isEmpty()) {
                        item {
                            Welcome(
                                unavailable = state.available == false,
                                onSuggestion = { viewModel.send(it) }
                            )
                        }
                    }
                    items(state.items, key = { it.id }) { item ->
                        ChatBubble(item, state.use24Hour, onOpenHabit, onEditHabit)
                    }
                    if (state.sending) item { TypingBubble() }
                }
                InputBar(
                    value = input,
                    onValueChange = {
                        if (it.isNotEmpty()) viewModel.interrupt()
                        input = it
                    },
                    sending = state.sending,
                    onSend = {
                        viewModel.send(input)
                        input = ""
                    },
                    onMic = ::listen
                )
            }
        }
    }
}

@Composable
private fun VoiceDialog(
    voices: List<VoiceOption>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assistant voice") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Tap a voice to hear it. Automatic uses the best voice on your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                VoiceRow("Automatic (best voice)", selected.isBlank()) { onSelect("") }
                if (voices.isEmpty()) {
                    Text("Loading voices…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                }
                voices.forEach { v -> VoiceRow(v.label, selected == v.name) { onSelect(v.name) } }
                Spacer(Modifier.height(8.dp))
                Text(
                    "For more natural voices, install them from your phone's text-to-speech settings (Speech Services by Google › Install voice data).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = {
            TextButton(onClick = {
                try {
                    context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: ActivityNotFoundException) {
                    context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }) { Text("More voices") }
        }
    )
}

@Composable
private fun VoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ConsentCard(modifier: Modifier, onAgree: () -> Unit, onDecline: () -> Unit) {
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center) {
        HabitzCard {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Text("Your habit assistant", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                "Create habits, set reminders and mark habits done by talking or typing.",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "To understand you, your messages and your habit names are sent to the HabitzTrackz server and an AI " +
                    "provider through OpenRouter. HabitzTrackz doesn't store them. Your history, notes and " +
                    "photos are never sent. Avoid sharing sensitive personal information.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDecline, modifier = Modifier.weight(1f)) { Text("Not now") }
                Button(onClick = onAgree, modifier = Modifier.weight(1f)) { Text("Agree") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Welcome(unavailable: Boolean, onSuggestion: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("How can I help?", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Tap the mic or type. I can create habits, add reminders and mark habits as done.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (unavailable) {
            HabitzCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                Text(
                    "The assistant isn't available right now. Please try again later.",
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SUGGESTIONS.forEach { s -> AssistChip(onClick = { onSuggestion(s) }, label = { Text(s) }) }
        }
    }
}

@Composable
private fun ChatBubble(
    item: ChatItem,
    use24Hour: Boolean,
    onOpenHabit: (Long) -> Unit,
    onEditHabit: (Long) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (item.fromUser) Alignment.End else Alignment.Start
    ) {
        Box(
            Modifier
                .widthIn(max = 320.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (item.fromUser) 18.dp else 4.dp,
                        bottomEnd = if (item.fromUser) 4.dp else 18.dp
                    )
                )
                .background(
                    when {
                        item.fromUser -> colors.primary
                        item.isError -> colors.errorContainer
                        else -> colors.surfaceVariant
                    }
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                item.text,
                color = when {
                    item.fromUser -> colors.onPrimary
                    item.isError -> colors.onErrorContainer
                    else -> colors.onSurfaceVariant
                },
                style = MaterialTheme.typography.bodyLarge
            )
        }
        when (val outcome = item.outcome) {
            is ActionOutcome.HabitCreated -> OutcomeCard(
                title = outcome.name,
                detail = reminderSummary(outcome.reminders, use24Hour),
                primary = "Open" to { onOpenHabit(outcome.habitId) },
                secondary = "Customize" to { onEditHabit(outcome.habitId) }
            )
            is ActionOutcome.RemindersAdded -> OutcomeCard(
                title = outcome.name,
                detail = "Added: " + reminderSummary(outcome.reminders, use24Hour),
                primary = "Open" to { onOpenHabit(outcome.habitId) },
                secondary = null
            )
            is ActionOutcome.Completed -> OutcomeCard(
                title = outcome.name,
                detail = "Done for today",
                primary = "Open" to { onOpenHabit(outcome.habitId) },
                secondary = null
            )
            else -> Unit
        }
    }
}

private fun reminderSummary(reminders: List<HabitReminder>, use24Hour: Boolean): String =
    if (reminders.isEmpty()) {
        "No reminder"
    } else {
        reminders.joinToString(", ") {
            HabitDayClock.formatTime(it.hour, it.minute, use24Hour) + if (it.isAlarmStyle) " (alarm)" else ""
        }
    }

@Composable
private fun OutcomeCard(
    title: String,
    detail: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>?
) {
    Spacer(Modifier.height(6.dp))
    HabitzCard(modifier = Modifier.widthIn(max = 320.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            secondary?.let { (label, action) -> TextButton(onClick = action) { Text(label) } }
            TextButton(onClick = primary.second) { Text(primary.first) }
        }
    }
}

@Composable
private fun TypingBubble() {
    Row(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        var seconds by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            while (true) {
                kotlinx.coroutines.delay(1000)
                seconds++
            }
        }
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(Modifier.size(8.dp))
        Text(
            when {
                seconds < 6 -> "Thinking…"
                seconds < 20 -> "Still working on it…"
                else -> "Waking up the assistant, almost there…"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    sending: Boolean,
    onSend: () -> Unit,
    onMic: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { onValueChange(it.take(1000)) },
            placeholder = { Text("Message") },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(24.dp),
            maxLines = 4,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (value.isNotBlank() && !sending) onSend() })
        )
        Spacer(Modifier.size(8.dp))
        if (value.isBlank()) {
            FilledIconButton(onClick = onMic, enabled = !sending, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.Mic, contentDescription = "Speak")
            }
        } else {
            FilledIconButton(onClick = onSend, enabled = !sending, modifier = Modifier.size(52.dp)) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
            }
        }
    }
}
