package com.habitztrackz.app.feature.onboarding

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.core.security.BiometricAuthManager
import com.habitztrackz.app.core.util.ImageAndStorageHelper
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.model.DashboardStyle
import com.habitztrackz.app.domain.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val habitRepository: HabitRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val biometricAuthManager: BiometricAuthManager
) : ViewModel() {

    fun completeOnboarding(
        displayName: String,
        photoPath: String?,
        themeMode: ThemeMode,
        dashboardStyle: DashboardStyle,
        dayStartHour: Int,
        enableBiometric: Boolean,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            val profile = habitRepository.ensureLocalProfile()
            habitRepository.saveProfile(
                profile.copy(
                    displayName = displayName.trim(),
                    photoPath = photoPath,
                    socialDisplayName = displayName.trim().ifBlank { "HabitBuilder" },
                    onboardingCompleted = true
                )
            )
            preferencesRepository.updateTheme(themeMode)
            preferencesRepository.updateDashboardStyle(dashboardStyle)
            preferencesRepository.updateDayStartBoundary(dayStartHour, 0)
            preferencesRepository.updateBiometricLock(enableBiometric)
            biometricAuthManager.markUnlocked()
            onDone()
        }
    }
}

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    var displayName by remember { mutableStateOf("") }
    var photoPath by remember { mutableStateOf<String?>(null) }
    var themeMode by remember { mutableStateOf(ThemeMode.SYSTEM) }
    var dashboardStyle by remember { mutableStateOf(DashboardStyle.DETAILED) }
    var dayStartHour by remember { mutableIntStateOf(0) }
    var enableBiometric by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            photoPath = ImageAndStorageHelper.compressAndStoreImage(
                context,
                uri,
                ImageAndStorageHelper.habitImagesDir(context)
            )
        }
    }

    Scaffold { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top step indicator & Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(4) { index ->
                        Box(
                            modifier = Modifier
                                .size(width = if (index == step) 24.dp else 8.dp, height = 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (index <= step) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                        )
                    }
                }
                if (step < 3) {
                    TextButton(onClick = { step = 3 }) { Text("Skip to setup") }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (step) {
                    0 -> {
                        OnboardingHero(
                            icon = Icons.Rounded.CloudOff,
                            title = "Welcome to HabitzTrackz",
                            body = "Build lasting habits with zero accounts, zero tracking, and zero cloud lock-in. Everything you track lives securely on your Android device and works 100% offline."
                        )
                        Spacer(Modifier.height(16.dp))
                        HabitzCard {
                            Text("What stays strictly local:", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "• All personal habits, schedules, and history\n• Daily journal entries, moods, and photos\n• Analytics, streaks, and achievements\n• Optional online Social Challenges share only progress %",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    1 -> {
                        OnboardingHero(
                            icon = Icons.Rounded.AutoGraph,
                            title = "Flexible Habit Engine",
                            body = "Track Yes/No checklists, measurable targets, timed durations, quit streaks, and daily limits. Streaks understand your real schedule so rest days never break momentum."
                        )
                        Spacer(Modifier.height(16.dp))
                        HabitzCard {
                            Text("Choose your dashboard feel", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DashboardStyle.entries.forEach { style ->
                                    FilterChip(
                                        selected = dashboardStyle == style,
                                        onClick = { dashboardStyle = style },
                                        label = { Text(style.displayName) }
                                    )
                                }
                            }
                        }
                    }
                    2 -> {
                        OnboardingHero(
                            icon = Icons.Rounded.Shield,
                            title = "Built for Privacy & Control",
                            body = "Protect your habits with Biometric or Device PIN lock, keep private habit names hidden on the lock screen, and create password-encrypted JSON backups anytime."
                        )
                        Spacer(Modifier.height(16.dp))
                        HabitzCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Text("Enable Biometric Lock", style = MaterialTheme.typography.titleSmall)
                                    }
                                    Text(
                                        "Require fingerprint, face, or device PIN whenever HabitzTrackz opens.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(checked = enableBiometric, onCheckedChange = { enableBiometric = it })
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Permissions (notifications, exact alarms, backup folders) are requested only when you choose to use those features.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    3 -> {
                        Text("Create Your Local Profile", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "One local profile per device — completely optional and editable anytime.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(20.dp))
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .clickable { photoPicker.launch("image/*") },
                            contentAlignment = Alignment.Center
                        ) {
                            if (photoPath != null && File(photoPath!!).exists()) {
                                AsyncImage(
                                    model = File(photoPath!!),
                                    contentDescription = "Profile photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Person,
                                    contentDescription = "Add optional profile photo",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Tap avatar to add optional photo",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Display Name (optional)") },
                            placeholder = { Text("e.g. Alex") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(16.dp))
                        HabitzCard {
                            Text("Theme", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ThemeMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = themeMode == mode,
                                        onClick = { themeMode = mode },
                                        label = { Text(mode.displayName.substringBefore(" ")) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text("Habit-Day Starts At", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Night owl? Set 3 AM or 4 AM so late check-ins count for today.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(0 to "12 AM", 3 to "3 AM", 4 to "4 AM", 5 to "5 AM").forEach { (hr, lbl) ->
                                    FilterChip(
                                        selected = dayStartHour == hr,
                                        onClick = { dayStartHour = hr },
                                        label = { Text(lbl) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (step > 0) {
                    OutlinedButton(
                        onClick = { step-- },
                        modifier = Modifier.weight(1f).height(50.dp)
                    ) {
                        Text("Back")
                    }
                }
                Button(
                    onClick = {
                        if (step < 3) {
                            step++
                        } else {
                            viewModel.completeOnboarding(
                                displayName = displayName,
                                photoPath = photoPath,
                                themeMode = themeMode,
                                dashboardStyle = dashboardStyle,
                                dayStartHour = dayStartHour,
                                enableBiometric = enableBiometric,
                                onDone = onFinished
                            )
                        }
                    },
                    modifier = Modifier.weight(1f).height(50.dp)
                ) {
                    Text(if (step < 3) "Continue" else "Start Tracking")
                }
            }
        }
    }
}

@Composable
private fun OnboardingHero(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String
) {
    Box(
        modifier = Modifier
            .size(80.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(40.dp)
        )
    }
    Spacer(Modifier.height(20.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(10.dp))
    Text(
        text = body,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
}
