package com.habitztrackz.app.feature.coach

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitztrackz.app.core.apps.AppSpace
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.util.MealPhoto
import com.habitztrackz.app.data.coach.MealType
import com.habitztrackz.app.data.local.tools.WorkoutSetEntity
import com.habitztrackz.app.data.remote.FoodItemDto
import com.habitztrackz.app.data.remote.NutritionDraftDto
import com.habitztrackz.app.data.remote.WorkoutDraftDto
import com.habitztrackz.app.data.repository.AssistantRepository
import com.habitztrackz.app.feature.workout.WorkoutMath
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoachAssistantScreen(onBack: () -> Unit, viewModel: CoachAssistantViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val app = viewModel.app
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    var input by rememberSaveable { mutableStateOf("") }
    var photo by remember { mutableStateOf<CoachPhoto?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }

    fun attach(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val jpeg = MealPhoto.load(context, uri)
            MealPhoto.clearCameraFiles(context)
            if (jpeg == null) snackbar.showSnackbar("This photo couldn't be opened. Try another one.") else photo = CoachPhoto(jpeg)
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { attach(it) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken) attach(cameraUri?.let(Uri::parse))
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { said ->
            input = listOf(input.trim(), said).filter { it.isNotEmpty() }.joinToString(" ")
        }
    }

    LaunchedEffect(state.items.size, state.sending) {
        val count = state.items.size + if (state.sending) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (app == AppSpace.WORKOUT) "Workout assistant" else "Nutrition assistant") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                actions = {
                    if (state.consent) {
                        IconButton(onClick = viewModel::newConversation, enabled = state.items.isNotEmpty() && !state.sending) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "New conversation")
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { pad ->
        if (!state.consent) {
            ConsentCard(app, Modifier.padding(pad), onAgree = viewModel::giveConsent, onDecline = onBack)
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.items.isEmpty()) item { Welcome(app) }
                items(state.items, key = { it.id }) { item ->
                    CoachBubble(item, onSave = { replace -> viewModel.save(item.id, replace) }, onDiscard = { viewModel.discard(item.id) })
                }
                if (state.sending) item { Working(app) }
            }
            photo?.let { p ->
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    PhotoView(p, Modifier.size(64.dp))
                    IconButton(onClick = { photo = null }) { Icon(Icons.Rounded.Close, contentDescription = "Remove photo") }
                    Text(
                        "Add what each part is and how much you ate.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            CoachInput(
                value = input,
                onValueChange = { input = it.take(AssistantRepository.MAX_COACH_CHARS) },
                placeholder = if (app == AppSpace.WORKOUT) "Paste or type your workout" else "What did you eat?",
                sending = state.sending,
                hasPhoto = photo != null,
                onCamera = if (app == AppSpace.WORKOUT) null else ({
                    val uri = MealPhoto.newCameraTarget(context)
                    cameraUri = uri.toString()
                    try {
                        takePhoto.launch(uri)
                    } catch (e: ActivityNotFoundException) {
                        scope.launch { snackbar.showSnackbar("No camera app found. Choose a photo instead.") }
                    }
                }),
                onGallery = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onMic = {
                    try {
                        speech.launch(
                            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                        )
                    } catch (e: ActivityNotFoundException) {
                        scope.launch { snackbar.showSnackbar("Voice input isn't available on this phone. Please type instead.") }
                    }
                },
                onSend = {
                    viewModel.send(input, photo)
                    input = ""
                    photo = null
                }
            )
        }
    }
}

@Composable
private fun ConsentCard(app: AppSpace, modifier: Modifier, onAgree: () -> Unit, onDecline: () -> Unit) {
    val workout = app == AppSpace.WORKOUT
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center) {
        HabitzCard {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = app.accent)
            Spacer(Modifier.height(8.dp))
            Text(if (workout) "Your workout assistant" else "Your nutrition assistant", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                if (workout) "Paste your gym notes. It cleans them up, and you check and save." else
                    "Send a photo of your plate, the menu, or just text. It works out calories and protein, and you check and save.",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(Modifier.height(12.dp))
            Text(
                (if (workout) "Your messages, your split, your recent and best sets and your plan notes"
                else "Your messages, meal photos, targets, today's and yesterday's food, average weight, saved foods and plan notes") +
                    " are sent to the HabitzTrackz server and an AI provider through OpenRouter. HabitzTrackz doesn't store them, but the " +
                    "free AI provider may. " + (if (workout) "Avoid" else "Photograph only your food, and avoid") + " sharing personal details.",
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

@Composable
private fun Welcome(app: AppSpace) {
    val examples = if (app == AppSpace.WORKOUT) {
        listOf("Lat pulldown 7th tile\n12 reps\n11 reps\n10 reps", "12 right 9 left", "5 reps with 7.5 kg and 6 reps with 5 kg", "Which exercises can I make heavier?")
    } else {
        listOf("Photo + \"circle 1 dal, small rectangle 3 roti, large rectangle rice\"", "Breakfast: 2 aloo paratha + curd", "Shake done", "How much protein is left today?")
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (app == AppSpace.WORKOUT) "What did you train?" else "What did you eat?", style = MaterialTheme.typography.headlineSmall)
        Text(
            if (app == AppSpace.WORKOUT) "Paste your notes the way you write them. For an older workout, add the date."
            else "Send a photo with the menu and amounts, or just type. Nothing is saved until you tap Save.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HabitzCard {
            Text("Examples", style = MaterialTheme.typography.labelLarge)
            examples.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}

@Composable
private fun CoachBubble(item: CoachItem, onSave: (Boolean) -> Unit, onDiscard: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (item.fromUser) Alignment.End else Alignment.Start) {
        item.photo?.let { PhotoView(it, Modifier.size(180.dp).padding(bottom = 6.dp)) }
        Box(
            Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(18.dp)).background(
                when {
                    item.fromUser -> colors.primary
                    item.isError -> colors.errorContainer
                    else -> colors.surfaceVariant
                }
            ).padding(horizontal = 14.dp, vertical = 10.dp)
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
        if (item.hasDraft) {
            Spacer(Modifier.height(6.dp))
            DraftCard(item, onSave, onDiscard)
        }
    }
}

/** The cleaned-up entry: check it, then Save. Also shown after saving, with the day's totals. */
@Composable
fun DraftCard(item: CoachItem, onSave: (Boolean) -> Unit, onDiscard: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = if (item.workout != null) AppSpace.WORKOUT.accent else AppSpace.SURPLUS.accent
    HabitzCard {
        item.nutrition?.let { NutritionDraftView(it) }
        item.workout?.let { WorkoutDraftView(it) }
        item.hints.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(top = 6.dp)) }
        if (item.replacesItemId != null && item.state == DraftState.OPEN) {
            Text("Replaces what you saved before.", style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(top = 6.dp))
        }
        when (item.state) {
            DraftState.OPEN -> {
                Spacer(Modifier.height(10.dp))
                if (item.existingSessionId != null || item.mayReplaceItemId != null) {
                    val meal = item.mayReplaceItemId != null
                    Text(if (meal) "You already saved this meal. Is this more food, or a correction?" else "You already logged this workout on that day.", style = MaterialTheme.typography.bodySmall, color = muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { onSave(false) }, modifier = Modifier.weight(1f)) { Text(if (meal) "Add" else "Keep both") }
                        Button(
                            onClick = { onSave(true) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = accent)
                        ) { Text("Replace") }
                    }
                    TextButton(onClick = onDiscard) { Text("Discard") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onDiscard, modifier = Modifier.weight(1f)) { Text("Discard") }
                        Button(
                            onClick = { onSave(false) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = accent)
                        ) { Text("Save") }
                    }
                }
                Text("Something wrong? Just type the correction.", style = MaterialTheme.typography.bodySmall, color = muted)
            }
            DraftState.SAVING -> Text("Saving…", style = MaterialTheme.typography.bodyMedium, color = muted, modifier = Modifier.padding(top = 8.dp))
            DraftState.SAVED -> {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Saved", style = MaterialTheme.typography.titleSmall, color = accent)
                }
                item.result.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
            }
            DraftState.CLOSED -> Text("Not saved", style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

private fun dayLabel(iso: String): String {
    val date = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return iso
    return when (date) {
        LocalDate.now() -> "Today"
        LocalDate.now().minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM"))
    }
}

@Composable
private fun FoodLine(name: String, kcal: Double, protein: Double, bold: Boolean = false) {
    val weight = if (bold) FontWeight.SemiBold else FontWeight.Normal
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = weight, modifier = Modifier.weight(1f))
        Text("${kcal.roundToInt()}", style = MaterialTheme.typography.bodyMedium, fontWeight = weight, textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
        Text("${protein.roundToInt()} g", style = MaterialTheme.typography.bodyMedium, fontWeight = weight, textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
    }
}

@Composable
private fun NutritionDraftView(draft: NutritionDraftDto) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    fun label(i: FoodItemDto) = i.name + (if (i.amount.isBlank()) "" else " · ${i.amount}") + if (i.estimated) " *" else ""
    draft.meals.forEach { m ->
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text("${MealType.of(m.meal)?.label ?: "Food"} · ${dayLabel(m.date)}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("kcal", style = MaterialTheme.typography.labelSmall, color = muted, textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
            Text("protein", style = MaterialTheme.typography.labelSmall, color = muted, textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
        }
        m.items.forEach { FoodLine(label(it), it.calories, it.proteinG) }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        FoodLine("Total", m.items.sumOf { it.calories }, m.items.sumOf { it.proteinG }, bold = true)
    }
    draft.shake?.let { s ->
        val portion = when (s.portion) { 1.0 -> "Daily shake"; 0.5 -> "Half of the daily shake"; else -> "Daily shake × ${WorkoutMath.formatKg(s.portion)}" }
        Text("$portion · ${dayLabel(s.date)}" + if (s.creatine) "" else " · no creatine", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
    }
    draft.weight?.let { Text("Weight ${WorkoutMath.formatKg(it.kg)} kg · ${dayLabel(it.date)}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp)) }
    if (draft.savedFoods.isNotEmpty()) {
        Text("Remember this food", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
        draft.savedFoods.forEach { FoodLine(label(it), it.calories, it.proteinG) }
    }
    if (draft.photoCheck.isNotBlank()) {
        Text("Photo: ${draft.photoCheck}", style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(top = 6.dp))
    }
    if ((draft.meals.flatMap { it.items } + draft.savedFoods).any { it.estimated }) {
        Text("* estimated", style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun WorkoutDraftView(draft: WorkoutDraftDto) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Text("${draft.day} · ${dayLabel(draft.date)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    draft.exercises.forEach { e ->
        Text(e.name + if (e.extra) " (extra)" else "", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        e.sets.groupBy { it.set }.forEach { (number, parts) ->
            val text = parts.joinToString(" + ") { s ->
                val (kg, written) = WorkoutMath.storedWeight(s.weight)
                WorkoutMath.setText(
                    WorkoutSetEntity(
                        sessionId = 0, exerciseName = e.name, setNumber = s.set, weightKg = kg, reps = s.reps, createdAtEpochMs = 0,
                        weightText = written, side = s.side, isDrop = s.drop
                    )
                )
            }
            Text("Set $number   $text", style = MaterialTheme.typography.bodyMedium, color = muted)
        }
    }
    if (draft.note.isNotBlank()) Text("Note: ${draft.note}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun PhotoView(photo: CoachPhoto, modifier: Modifier) {
    val bitmap = remember(photo) { BitmapFactory.decodeByteArray(photo.jpeg, 0, photo.jpeg.size)?.asImageBitmap() }
    if (bitmap != null) {
        Image(bitmap, contentDescription = "Meal photo", contentScale = ContentScale.Crop, modifier = modifier.clip(RoundedCornerShape(12.dp)))
    }
}

@Composable
private fun Working(app: AppSpace) {
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); seconds++ } }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            when {
                seconds < 12 -> if (app == AppSpace.WORKOUT) "Reading your workout…" else "Working out your meal…"
                seconds < 40 -> "Still working on it…"
                else -> "Almost there. Free AI is busy sometimes…"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CoachInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    sending: Boolean,
    hasPhoto: Boolean,
    onCamera: (() -> Unit)?,
    onGallery: () -> Unit,
    onMic: () -> Unit,
    onSend: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onCamera != null) {
            Box {
                IconButton(onClick = { menu = true }, enabled = !sending) { Icon(Icons.Rounded.AddAPhoto, contentDescription = "Add a meal photo") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Take a photo") }, onClick = { menu = false; onCamera() })
                    DropdownMenuItem(text = { Text("Choose a photo") }, onClick = { menu = false; onGallery() })
                }
            }
        }
        // Enter makes a new line: pasted notes and menus have many.
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder) },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(24.dp),
            maxLines = 6,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
        )
        Spacer(Modifier.width(8.dp))
        if (value.isBlank() && !hasPhoto) {
            FilledIconButton(onClick = onMic, enabled = !sending, modifier = Modifier.size(52.dp)) { Icon(Icons.Rounded.Mic, contentDescription = "Speak") }
        } else {
            FilledIconButton(onClick = onSend, enabled = !sending, modifier = Modifier.size(52.dp)) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
            }
        }
    }
}
