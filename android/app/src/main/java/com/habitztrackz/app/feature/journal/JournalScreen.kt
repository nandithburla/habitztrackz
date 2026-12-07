package com.habitztrackz.app.feature.journal

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.habitztrackz.app.core.components.EmptyStateCard
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.core.util.AppStorageUsage
import com.habitztrackz.app.core.util.ImageAndStorageHelper
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.JournalEntry
import com.habitztrackz.app.domain.model.JournalMood
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import javax.inject.Inject

data class JournalUiState(
    val entries: List<JournalEntry> = emptyList(),
    val habits: List<Habit> = emptyList(),
    val searchQuery: String = "",
    val storageUsage: AppStorageUsage? = null
)

@HiltViewModel
class JournalViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val habitRepository: HabitRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val refreshTick = MutableStateFlow(0)

    val uiState: StateFlow<JournalUiState> = combine(
        habitRepository.observeJournalEntries(),
        habitRepository.observeActiveHabits(),
        searchQuery,
        refreshTick
    ) { entries, habits, query, _ ->
        val filtered = if (query.isBlank()) entries else entries.filter { e ->
            e.content.contains(query, ignoreCase = true) ||
                e.tags.any { it.contains(query, ignoreCase = true) }
        }
        JournalUiState(
            entries = filtered,
            habits = habits,
            searchQuery = query,
            storageUsage = ImageAndStorageHelper.calculateStorageUsage(appContext)
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), JournalUiState())

    fun setSearch(query: String) {
        searchQuery.value = query
    }

    fun saveEntry(entry: JournalEntry) {
        viewModelScope.launch {
            habitRepository.saveJournalEntry(entry)
            habitRepository.evaluateChallengesAndAchievements(LocalDate.now())
            refreshTick.value++
        }
    }

    fun deleteEntry(entry: JournalEntry) {
        viewModelScope.launch {
            entry.photoPaths.forEach { path -> runCatching { File(path).delete() } }
            habitRepository.deleteJournalEntry(entry)
            refreshTick.value++
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun JournalScreen(
    initialDateIso: String? = null,
    onOpenBackupSettings: () -> Unit,
    viewModel: JournalViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editingDate by remember { mutableStateOf<LocalDate?>(null) }

    LaunchedEffect(initialDateIso) {
        if (!initialDateIso.isNullOrBlank()) {
            runCatching { LocalDate.parse(initialDateIso) }.onSuccess { editingDate = it }
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Daily Journal") }) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editingDate = LocalDate.now() },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Write today's journal")
            }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "journal_search") {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearch,
                    placeholder = { Text("Search journal notes or tags...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            state.storageUsage?.let { usage ->
                item(key = "storage_bar") {
                    HabitzCard(onClick = onOpenBackupSettings) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Local Journal Storage", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${usage.journalPhotoCount} compressed photos · ${ImageAndStorageHelper.formatBytes(usage.journalPhotosBytes)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text("Backup →", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            if (state.entries.isEmpty()) {
                item(key = "empty_journal") {
                    EmptyStateCard(
                        icon = Icons.Rounded.Book,
                        title = "Capture your daily reflections",
                        description = "Record your mood, tags, compressed photos, and habit-specific notes privately on your device.",
                        actionLabel = "Write Today's Entry",
                        onAction = { editingDate = LocalDate.now() }
                    )
                }
            } else {
                items(state.entries, key = { it.date.toString() }) { entry ->
                    HabitzCard(onClick = { editingDate = entry.date }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                HabitDayClock.formatDate(entry.date, "EEE, MMM d, yyyy"),
                                style = MaterialTheme.typography.titleMedium
                            )
                            entry.mood?.let { m ->
                                Text("${m.emoji} ${m.label}", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        if (entry.content.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(entry.content, style = MaterialTheme.typography.bodyLarge)
                        }
                        if (entry.tags.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                entry.tags.forEach { tag ->
                                    FilterChip(selected = false, onClick = {}, label = { Text("#$tag") })
                                }
                            }
                        }
                        if (entry.photoPaths.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                entry.photoPaths.forEach { path ->
                                    val file = File(path)
                                    if (file.exists()) {
                                        AsyncImage(
                                            model = file,
                                            contentDescription = "Journal photo",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(12.dp))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingDate?.let { date ->
        val existing = state.entries.firstOrNull { it.date == date }
        JournalEditorDialog(
            date = date,
            existing = existing,
            habits = state.habits,
            onDismiss = { editingDate = null },
            onSave = { updated ->
                viewModel.saveEntry(updated)
                editingDate = null
            },
            onDelete = existing?.let {
                {
                    viewModel.deleteEntry(it)
                    editingDate = null
                }
            }
        )
    }
}

@Composable
private fun JournalEditorDialog(
    date: LocalDate,
    existing: JournalEntry?,
    habits: List<Habit>,
    onDismiss: () -> Unit,
    onSave: (JournalEntry) -> Unit,
    onDelete: (() -> Unit)?
) {
    val context = LocalContext.current
    var content by remember(existing) { mutableStateOf(existing?.content ?: "") }
    var mood by remember(existing) { mutableStateOf(existing?.mood) }
    var tagsText by remember(existing) { mutableStateOf(existing?.tags?.joinToString(", ") ?: "") }
    var photoPaths by remember(existing) { mutableStateOf(existing?.photoPaths ?: emptyList()) }
    var selectedHabitForNote by remember { mutableStateOf(habits.firstOrNull()?.id) }
    var habitNotes by remember(existing) { mutableStateOf(existing?.habitNotes ?: emptyMap()) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val saved = ImageAndStorageHelper.compressAndStoreImage(context, uri)
            if (saved != null) photoPaths = photoPaths + saved
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(HabitDayClock.formatDate(date, "MMM d, yyyy"))
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete entry")
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Mood", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    JournalMood.entries.forEach { m ->
                        FilterChip(
                            selected = mood == m,
                            onClick = { mood = if (mood == m) null else m },
                            label = { Text("${m.emoji} ${m.label}") }
                        )
                    }
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Reflection") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags (comma separated)") },
                    placeholder = { Text("gratitude, energy, focus") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = { photoPicker.launch("image/*") }) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Attach Compressed Photo (${photoPaths.size})")
                }
                if (habits.isNotEmpty()) {
                    Text("Habit-Specific Note", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        habits.forEach { h ->
                            FilterChip(
                                selected = selectedHabitForNote == h.id,
                                onClick = { selectedHabitForNote = h.id },
                                label = { Text(h.name) }
                            )
                        }
                    }
                    selectedHabitForNote?.let { hid ->
                        OutlinedTextField(
                            value = habitNotes[hid] ?: "",
                            onValueChange = { v -> habitNotes = habitNotes + (hid to v) },
                            label = { Text("Note for selected habit") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val parsedTags = tagsText.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
                onSave(
                    JournalEntry(
                        id = existing?.id ?: 0,
                        date = date,
                        content = content.trim(),
                        mood = mood,
                        tags = parsedTags,
                        photoPaths = photoPaths,
                        habitNotes = habitNotes.filterValues { it.isNotBlank() }
                    )
                )
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
