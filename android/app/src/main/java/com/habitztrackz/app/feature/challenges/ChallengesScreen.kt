package com.habitztrackz.app.feature.challenges

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.core.components.EmptyStateCard
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.components.SectionHeader
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.data.repository.SocialChallengeRepository
import com.habitztrackz.app.domain.engine.ChallengeProgressEngine
import com.habitztrackz.app.domain.engine.PersonalChallengeTemplate
import com.habitztrackz.app.domain.model.ChallengeGoalType
import com.habitztrackz.app.domain.model.ChallengeStatus
import com.habitztrackz.app.domain.model.SocialMembership
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.LocalProfile
import com.habitztrackz.app.domain.model.PersonalChallenge
import com.habitztrackz.app.domain.model.SocialChallenge
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class ChallengesUiState(
    val profile: LocalProfile? = null,
    val habits: List<Habit> = emptyList(),
    val personalChallenges: List<PersonalChallenge> = emptyList(),
    val socialChallenges: List<SocialChallenge> = emptyList(),
    val isSocialLoading: Boolean = false,
    val socialStatusMessage: String? = null
)

@HiltViewModel
class ChallengesViewModel @Inject constructor(
    private val habitRepository: HabitRepository,
    private val socialRepository: SocialChallengeRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val isLoading = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ChallengesUiState> = combine(
        habitRepository.observeProfile(),
        habitRepository.observeActiveHabits(),
        habitRepository.observePersonalChallenges(),
        socialRepository.observeCachedChallenges(),
        combine(isLoading, message) { l, m -> l to m }
    ) { profile, habits, personal, social, (loading, msg) ->
        ChallengesUiState(
            profile = profile,
            habits = habits,
            personalChallenges = personal,
            socialChallenges = social,
            isSocialLoading = loading,
            socialStatusMessage = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ChallengesUiState())

    init {
        viewModelScope.launch {
            habitRepository.evaluateChallengesAndAchievements(LocalDate.now())
        }
    }

    fun clearMessage() { message.value = null }

    fun startTemplate(tpl: PersonalChallengeTemplate, linkedHabitId: Long?) {
        viewModelScope.launch {
            val today = currentHabitDate()
            habitRepository.savePersonalChallenge(
                PersonalChallenge(
                    title = tpl.title,
                    description = tpl.description,
                    templateCode = tpl.code,
                    linkedHabitId = linkedHabitId,
                    goalType = tpl.goalType,
                    targetValue = tpl.targetValue,
                    startDate = today,
                    endDate = today.plusDays((tpl.durationDays - 1).coerceAtLeast(1).toLong())
                )
            )
            habitRepository.evaluateChallengesAndAchievements(today)
            message.value = "Started \"${tpl.title}\""
        }
    }

    fun createCustomPersonalChallenge(
        title: String,
        description: String,
        goalType: ChallengeGoalType,
        targetValue: Int,
        durationDays: Int,
        linkedHabitId: Long?
    ) {
        viewModelScope.launch {
            val today = currentHabitDate()
            habitRepository.savePersonalChallenge(
                PersonalChallenge(
                    title = title.trim(),
                    description = description.trim(),
                    linkedHabitId = linkedHabitId,
                    goalType = goalType,
                    targetValue = targetValue.coerceAtLeast(1),
                    startDate = today,
                    endDate = today.plusDays((durationDays - 1).coerceAtLeast(1).toLong())
                )
            )
            habitRepository.evaluateChallengesAndAchievements(today)
            message.value = "Personal challenge created."
        }
    }

    fun deletePersonalChallenge(ch: PersonalChallenge) {
        viewModelScope.launch { habitRepository.deletePersonalChallenge(ch) }
    }

    fun updateSocialDisplayName(name: String) {
        viewModelScope.launch {
            val p = habitRepository.ensureLocalProfile()
            habitRepository.saveProfile(p.copy(socialDisplayName = name.trim()))
            message.value = "Updated social display name."
        }
    }

    fun createSocialChallenge(title: String, description: String, durationDays: Int, linkedHabitId: Long?) {
        viewModelScope.launch {
            isLoading.value = true
            val today = currentHabitDate()
            socialRepository.createSocialChallenge(
                title = title,
                description = description,
                startDate = today,
                endDate = today.plusDays((durationDays - 1).coerceAtLeast(1).toLong()),
                linkedHabitId = linkedHabitId
            ).fold(
                onSuccess = {
                    habitRepository.evaluateChallengesAndAchievements(today)
                    message.value = "Social challenge created! Invite code: ${it.inviteCode}"
                },
                onFailure = {
                    message.value = it.message ?: "Challenge server unavailable. Your personal tracking is unaffected."
                }
            )
            isLoading.value = false
        }
    }

    fun joinSocialChallenge(inviteCode: String, linkedHabitId: Long?) {
        viewModelScope.launch {
            isLoading.value = true
            socialRepository.requestToJoinByCode(inviteCode, linkedHabitId).fold(
                onSuccess = {
                    habitRepository.evaluateChallengesAndAchievements(currentHabitDate())
                    message.value = "Join request sent for \"${it.title}\". Waiting for creator approval."
                },
                onFailure = {
                    message.value = it.message ?: "Could not join the challenge."
                }
            )
            isLoading.value = false
        }
    }

    fun linkLocalHabitToSocial(serverId: String, habitId: Long?) {
        viewModelScope.launch {
            socialRepository.linkLocalHabit(serverId, habitId)
            message.value = "Updated linked local habit. Only progress % is ever shared."
        }
    }

    fun syncSocialProgress(serverId: String) {
        viewModelScope.launch {
            isLoading.value = true
            val today = currentHabitDate()
            socialRepository.syncMyProgress(serverId, today).fold(
                onSuccess = { message.value = "Synced ${String.format("%.0f", it.myProgressPercent)}% progress." },
                onFailure = { message.value = it.message ?: "Could not share progress." }
            )
            isLoading.value = false
        }
    }

    fun refreshSocialChallenge(serverId: String) {
        viewModelScope.launch {
            isLoading.value = true
            socialRepository.refreshChallenge(serverId).fold(
                onSuccess = { message.value = "Leaderboard refreshed." },
                onFailure = { message.value = it.message ?: "Offline — showing cached standings." }
            )
            isLoading.value = false
        }
    }

    fun decideJoinRequest(serverId: String, requestId: String, approve: Boolean) {
        viewModelScope.launch {
            isLoading.value = true
            socialRepository.decideJoinRequest(serverId, requestId, approve).fold(
                onSuccess = { message.value = if (approve) "Participant approved." else "Join request rejected." },
                onFailure = { message.value = it.message ?: "Action failed." }
            )
            isLoading.value = false
        }
    }

    fun removeParticipant(serverId: String, participantId: String) {
        viewModelScope.launch {
            isLoading.value = true
            socialRepository.removeParticipant(serverId, participantId).fold(
                onSuccess = { message.value = "Participant removed." },
                onFailure = { message.value = it.message ?: "Removal failed." }
            )
            isLoading.value = false
        }
    }

    fun leaveChallenge(serverId: String) {
        viewModelScope.launch {
            isLoading.value = true
            socialRepository.leaveChallenge(serverId).fold(
                onSuccess = { message.value = "You left the challenge." },
                onFailure = { message.value = it.message ?: "Could not leave the challenge." }
            )
            isLoading.value = false
        }
    }

    fun transferCreator(serverId: String, participantId: String) {
        viewModelScope.launch {
            isLoading.value = true
            socialRepository.transferCreator(serverId, participantId).fold(
                onSuccess = { message.value = "Creator role handed over." },
                onFailure = { message.value = it.message ?: "Could not hand over the creator role." }
            )
            isLoading.value = false
        }
    }

    fun terminateEarly(serverId: String) {
        viewModelScope.launch {
            isLoading.value = true
            socialRepository.terminateEarly(serverId).fold(
                onSuccess = { message.value = "Challenge ended early. Final standings retained." },
                onFailure = { message.value = it.message ?: "Could not end the challenge." }
            )
            isLoading.value = false
        }
    }

    private suspend fun currentHabitDate(): LocalDate {
        val prefs = preferencesRepository.getSnapshot()
        return HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChallengesScreen(
    initialInviteCode: String? = null,
    viewModel: ChallengesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var activeTab by remember { mutableIntStateOf(if (!initialInviteCode.isNullOrBlank()) 1 else 0) }
    var showCreatePersonal by remember { mutableStateOf(false) }
    var showCreateSocial by remember { mutableStateOf(false) }
    var showJoinSocial by remember { mutableStateOf(!initialInviteCode.isNullOrBlank()) }
    var linkingSocialServerId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.socialStatusMessage) {
        val msg = state.socialStatusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessage()
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Challenges") }) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "challenge_tabs") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        label = { Text("Personal (Offline)") }
                    )
                    FilterChip(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        label = { Text("Social (Online)") }
                    )
                }
            }

            if (activeTab == 0) {
                item(key = "personal_actions") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Your Personal Challenges", style = MaterialTheme.typography.titleMedium)
                        Button(onClick = { showCreatePersonal = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Custom")
                        }
                    }
                }

                if (state.personalChallenges.isEmpty()) {
                    item(key = "empty_personal") {
                        EmptyStateCard(
                            icon = Icons.Rounded.EmojiEvents,
                            title = "No active personal challenges",
                            description = "Pick a predefined template below or create a custom goal. Challenges auto-complete when you hit 100%."
                        )
                    }
                } else {
                    items(state.personalChallenges, key = { "pc_${it.id}" }) { ch ->
                        HabitzCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ch.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${ch.status.label} · ${ch.startDate} to ${ch.endDate}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { viewModel.deletePersonalChallenge(ch) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete challenge")
                                }
                            }
                            if (ch.description.isNotBlank()) {
                                Text(ch.description, style = MaterialTheme.typography.bodyMedium)
                            }
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { ch.progressPercent },
                                modifier = Modifier.fillMaxWidth().height(7.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${ch.currentValue} / ${ch.targetValue} (${(ch.progressPercent * 100).toInt()}%) · ${ch.goalType.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item(key = "templates_header") {
                    SectionHeader(title = "Predefined Templates", subtitle = "Start an offline challenge in one tap")
                }

                items(ChallengeProgressEngine.predefinedTemplates(), key = { it.code }) { tpl ->
                    HabitzCard {
                        Text(tpl.title, style = MaterialTheme.typography.titleSmall)
                        Text(tpl.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${tpl.durationDays} days · Target ${tpl.targetValue}", style = MaterialTheme.typography.labelSmall)
                            OutlinedButton(onClick = { viewModel.startTemplate(tpl, null) }) {
                                Text("Start")
                            }
                        }
                    }
                }
            } else {
                // Social Challenges Tab (Honour-based, online optional)
                item(key = "social_privacy_card") {
                    HabitzCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Privacy-First Honour-Based Challenges", style = MaterialTheme.typography.titleSmall)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Social challenges require internet. Only your anonymous ID, chosen display name, and linked habit progress % are sent—never personal habit names, journals, notes, or photos. Progress is honour-based and self-reported.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                item(key = "social_identity") {
                    var nameDraft by remember(state.profile?.socialDisplayName) {
                        mutableStateOf(state.profile?.socialDisplayName ?: "HabitBuilder")
                    }
                    HabitzCard {
                        Text("Anonymous Participant Profile", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Anonymous ID: ${state.profile?.anonymousSocialId?.take(8) ?: "..."}...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = nameDraft,
                                onValueChange = { nameDraft = it },
                                label = { Text("Display Name") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = { viewModel.updateSocialDisplayName(nameDraft) }) {
                                Text("Save")
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showCreateSocial = true }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Create")
                            }
                            OutlinedButton(onClick = { showJoinSocial = true }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.GroupAdd, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Join Code")
                            }
                        }
                        if (state.isSocialLoading) {
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("Connecting to challenge server...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                if (state.socialChallenges.isEmpty()) {
                    item(key = "empty_social") {
                        EmptyStateCard(
                            icon = Icons.Rounded.Groups,
                            title = "No social challenges yet",
                            description = "Create a challenge to get a shareable invite code, or join a friend's challenge with their code."
                        )
                    }
                } else {
                    items(state.socialChallenges, key = { it.serverId }) { sc ->
                        val linkedHabitName = state.habits.firstOrNull { it.id == sc.linkedHabitId }?.name
                        HabitzCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sc.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        (if (sc.isCreator && sc.inviteCode.isNotBlank()) "Code: ${sc.inviteCode} · " else "") +
                                            "${sc.status.label} · ${sc.startDateIso} → ${sc.endDateIso}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        if (sc.isCreator) "You are the host" else sc.membership.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row {
                                    if (sc.isCreator && sc.inviteCode.isNotBlank() && sc.status == ChallengeStatus.ACTIVE) IconButton(onClick = {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(
                                                Intent.EXTRA_TEXT,
                                                "Join my HabitzTrackz challenge \"${sc.title}\"!\nInvite Code: ${sc.inviteCode}\nLink: habitztrackz://challenge/join/${sc.inviteCode}"
                                            )
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Share Challenge Invite"))
                                    }) {
                                        Icon(Icons.Rounded.Share, contentDescription = "Share invite")
                                    }
                                    IconButton(onClick = { viewModel.refreshSocialChallenge(sc.serverId) }) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                                    }
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { linkingSocialServerId = sc.serverId }) {
                                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (linkedHabitName != null) "Linked: $linkedHabitName" else "Link Local Habit")
                                }
                                if (sc.status == ChallengeStatus.ACTIVE && sc.linkedHabitId != null && sc.membership == SocialMembership.APPROVED) {
                                    Button(onClick = { viewModel.syncSocialProgress(sc.serverId) }) {
                                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Sync %")
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            if (sc.membership == SocialMembership.PENDING) {
                                Text(
                                    "The leaderboard becomes visible once the host approves your request.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Text("Leaderboard (${sc.participants.size})", style = MaterialTheme.typography.titleSmall)
                            }
                            Spacer(Modifier.height(4.dp))
                            sc.participants.forEachIndexed { idx, p ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    val rank = if (p.rank > 0) p.rank else idx + 1
                                    val you = if (p.participantId == sc.myParticipantId) " (You)" else ""
                                    Text("$rank. ${p.displayName}${if (p.isCreator) " (Host)" else ""}$you", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("${String.format("%.0f", p.progressPercent)}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                        if (sc.isCreator && !p.isCreator && sc.status == ChallengeStatus.ACTIVE) {
                                            TextButton(onClick = { viewModel.transferCreator(sc.serverId, p.participantId) }) {
                                                Text("Make host", style = MaterialTheme.typography.labelSmall)
                                            }
                                            IconButton(
                                                onClick = { viewModel.removeParticipant(sc.serverId, p.participantId) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Remove participant", modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            if (sc.isCreator && sc.pendingJoinRequests.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text("Pending Join Requests (${sc.pendingJoinRequests.size})", style = MaterialTheme.typography.titleSmall)
                                sc.pendingJoinRequests.forEach { req ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(req.displayName, style = MaterialTheme.typography.bodyMedium)
                                        Row {
                                            IconButton(onClick = { viewModel.decideJoinRequest(sc.serverId, req.requestId, true) }) {
                                                Icon(Icons.Rounded.Check, contentDescription = "Approve")
                                            }
                                            IconButton(onClick = { viewModel.decideJoinRequest(sc.serverId, req.requestId, false) }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Reject")
                                            }
                                        }
                                    }
                                }
                            }

                            if (!sc.isCreator) {
                                Spacer(Modifier.height(6.dp))
                                TextButton(onClick = { viewModel.leaveChallenge(sc.serverId) }) {
                                    Text(
                                        when (sc.membership) {
                                            SocialMembership.PENDING -> "Withdraw join request"
                                            SocialMembership.REJECTED, SocialMembership.REMOVED -> "Remove from this device"
                                            SocialMembership.APPROVED -> "Leave challenge"
                                        }
                                    )
                                }
                            }

                            if (sc.isCreator && sc.status == ChallengeStatus.ACTIVE) {
                                Spacer(Modifier.height(6.dp))
                                TextButton(onClick = { viewModel.terminateEarly(sc.serverId) }) {
                                    Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("End Challenge Early (Retain Results)")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePersonal) {
        CreatePersonalChallengeDialog(
            habits = state.habits,
            onDismiss = { showCreatePersonal = false },
            onCreate = { title, desc, goal, target, days, linkedId ->
                viewModel.createCustomPersonalChallenge(title, desc, goal, target, days, linkedId)
                showCreatePersonal = false
            }
        )
    }

    if (showCreateSocial) {
        CreateSocialChallengeDialog(
            habits = state.habits,
            onDismiss = { showCreateSocial = false },
            onCreate = { title, desc, days, linkedId ->
                viewModel.createSocialChallenge(title, desc, days, linkedId)
                showCreateSocial = false
            }
        )
    }

    if (showJoinSocial) {
        JoinSocialChallengeDialog(
            initialCode = initialInviteCode ?: "",
            habits = state.habits,
            onDismiss = { showJoinSocial = false },
            onJoin = { code, linkedId ->
                viewModel.joinSocialChallenge(code, linkedId)
                showJoinSocial = false
            }
        )
    }

    linkingSocialServerId?.let { serverId ->
        LinkLocalHabitDialog(
            habits = state.habits,
            onDismiss = { linkingSocialServerId = null },
            onSelect = { habitId ->
                viewModel.linkLocalHabitToSocial(serverId, habitId)
                linkingSocialServerId = null
            }
        )
    }
}

@Composable
private fun CreatePersonalChallengeDialog(
    habits: List<Habit>,
    onDismiss: () -> Unit,
    onCreate: (String, String, ChallengeGoalType, Int, Int, Long?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var goalType by remember { mutableStateOf(ChallengeGoalType.TOTAL_COMPLETIONS) }
    var target by remember { mutableStateOf("21") }
    var days by remember { mutableStateOf("21") }
    var linkedHabitId by remember { mutableStateOf<Long?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Personal Challenge") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChallengeGoalType.entries.forEach { g ->
                        FilterChip(selected = goalType == g, onClick = { goalType = g }, label = { Text(g.displayName) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = target,
                        onValueChange = { target = it },
                        label = { Text("Goal Target") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = days,
                        onValueChange = { days = it },
                        label = { Text("Duration (days)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (habits.isNotEmpty()) {
                    Text("Scope (optional specific habit)", style = MaterialTheme.typography.labelSmall)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = linkedHabitId == null, onClick = { linkedHabitId = null }, label = { Text("All Habits") })
                        habits.forEach { h ->
                            FilterChip(selected = linkedHabitId == h.id, onClick = { linkedHabitId = h.id }, label = { Text(h.name) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (title.isNotBlank()) {
                    onCreate(title, desc, goalType, target.toIntOrNull() ?: 21, days.toIntOrNull() ?: 21, linkedHabitId)
                }
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CreateSocialChallengeDialog(
    habits: List<Habit>,
    onDismiss: () -> Unit,
    onCreate: (String, String, Int, Long?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var days by remember { mutableStateOf("14") }
    var linkedHabitId by remember { mutableStateOf(habits.firstOrNull()?.id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Social Challenge") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Challenge Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Rules / Description") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = days,
                    onValueChange = { days = it },
                    label = { Text("Duration (days)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (habits.isNotEmpty()) {
                    Text("Link local habit (only % shared)", style = MaterialTheme.typography.labelSmall)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        habits.forEach { h ->
                            FilterChip(selected = linkedHabitId == h.id, onClick = { linkedHabitId = h.id }, label = { Text(h.name) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (title.isNotBlank()) {
                    onCreate(title, desc, days.toIntOrNull() ?: 14, linkedHabitId)
                }
            }) { Text("Create Online") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun JoinSocialChallengeDialog(
    initialCode: String,
    habits: List<Habit>,
    onDismiss: () -> Unit,
    onJoin: (String, Long?) -> Unit
) {
    var code by remember { mutableStateOf(initialCode) }
    var linkedHabitId by remember { mutableStateOf(habits.firstOrNull()?.id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Join Social Challenge") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase() },
                    label = { Text("Invite Code") },
                    placeholder = { Text("HTZ-XXXX-XXXX-XXXX") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "The challenge creator will approve or decline your join request. Only your chosen display name and progress % are ever shared.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (habits.isNotEmpty()) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        habits.forEach { h ->
                            FilterChip(selected = linkedHabitId == h.id, onClick = { linkedHabitId = h.id }, label = { Text(h.name) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { if (code.isNotBlank()) onJoin(code, linkedHabitId) }) { Text("Request to Join") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun LinkLocalHabitDialog(
    habits: List<Habit>,
    onDismiss: () -> Unit,
    onSelect: (Long?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link One Local Habit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Privacy guarantee: your local habit name, notes, and history stay strictly on this device. Only the numeric progress % (0–100%) is transmitted when you sync.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                habits.forEach { h ->
                    OutlinedButton(onClick = { onSelect(h.id) }, modifier = Modifier.fillMaxWidth()) {
                        Text(h.name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
