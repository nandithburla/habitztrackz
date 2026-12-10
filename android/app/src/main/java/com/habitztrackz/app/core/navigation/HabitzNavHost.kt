package com.habitztrackz.app.core.navigation

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.habitztrackz.app.feature.assistant.AssistantScreen
import com.habitztrackz.app.feature.achievements.AchievementsScreen
import com.habitztrackz.app.feature.analytics.AnalyticsScreen
import com.habitztrackz.app.feature.calendar.CalendarScreen
import com.habitztrackz.app.feature.challenges.ChallengesScreen
import com.habitztrackz.app.feature.dashboard.DashboardScreen
import com.habitztrackz.app.feature.habit.CreateEditHabitScreen
import com.habitztrackz.app.feature.habit.HabitDetailScreen
import com.habitztrackz.app.feature.habit.HabitHistoryScreen
import com.habitztrackz.app.feature.journal.JournalScreen
import com.habitztrackz.app.feature.onboarding.OnboardingScreen
import com.habitztrackz.app.feature.update.AboutUpdatesScreen
import com.habitztrackz.app.feature.settings.BackupRestoreScreen
import com.habitztrackz.app.feature.settings.LegalInfoScreen
import com.habitztrackz.app.feature.settings.NotificationSettingsScreen
import com.habitztrackz.app.feature.settings.PrivacySecurityScreen
import com.habitztrackz.app.feature.settings.SettingsScreen

object Routes {
    const val ONBOARDING = "onboarding"
    const val DASHBOARD = "dashboard"
    const val CALENDAR = "calendar"
    const val ANALYTICS = "analytics"
    const val JOURNAL = "journal"
    const val JOURNAL_DATE = "journal?date={date}"
    const val CHALLENGES = "challenges"
    const val CHALLENGES_CODE = "challenges?inviteCode={inviteCode}"
    const val CREATE_HABIT = "create_habit"
    const val EDIT_HABIT = "edit_habit/{habitId}"
    const val HABIT_DETAIL = "habit_detail/{habitId}"
    const val HABIT_HISTORY = "habit_history/{habitId}"
    const val ACHIEVEMENTS = "achievements"
    const val SETTINGS = "settings"
    const val ASSISTANT = "assistant"
    const val SETTINGS_PRIVACY = "settings/privacy"
    const val SETTINGS_NOTIFICATIONS = "settings/notifications"
    const val SETTINGS_BACKUP = "settings/backup"
    const val SETTINGS_UPDATES = "settings/updates"
    const val SETTINGS_LEGAL = "settings/legal/{docType}"
}

private data class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val bottomTabs = listOf(
    BottomNavTab(Routes.DASHBOARD, "Today", Icons.Rounded.CheckCircle),
    BottomNavTab(Routes.CALENDAR, "Calendar", Icons.Rounded.CalendarMonth),
    BottomNavTab(Routes.ANALYTICS, "Insights", Icons.Rounded.AutoGraph),
    BottomNavTab(Routes.JOURNAL, "Journal", Icons.Rounded.Book),
    BottomNavTab(Routes.CHALLENGES, "Compete", Icons.Rounded.Groups)
)

@Composable
fun HabitzRootScaffold(
    onboardingCompleted: Boolean,
    initialDeepLink: String?,
    onDeepLinkConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val showBottomBar = currentRoute in setOf(
        Routes.DASHBOARD,
        Routes.CALENDAR,
        Routes.ANALYTICS,
        Routes.JOURNAL,
        Routes.JOURNAL_DATE,
        Routes.CHALLENGES,
        Routes.CHALLENGES_CODE
    )

    LaunchedEffect(initialDeepLink, onboardingCompleted) {
        if (!onboardingCompleted || initialDeepLink.isNullOrBlank()) return@LaunchedEffect
        val uri = runCatching { Uri.parse(initialDeepLink) }.getOrNull()
        if (uri != null && uri.scheme == "habitztrackz") {
            when (uri.host) {
                "habit" -> {
                    val id = uri.pathSegments.firstOrNull()?.toLongOrNull()
                    if (id != null) navController.navigate("habit_detail/$id")
                }
                "challenge" -> {
                    val code = uri.pathSegments.getOrNull(1)
                    if (!code.isNullOrBlank()) navController.navigate("challenges?inviteCode=$code")
                }
                "journal" -> {
                    val dateIso = uri.pathSegments.firstOrNull()
                    if (!dateIso.isNullOrBlank()) navController.navigate("journal?date=$dateIso")
                }
            }
            onDeepLinkConsumed()
        }
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    bottomTabs.forEach { tab ->
                        val selected = currentRoute?.startsWith(tab.route) == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = if (onboardingCompleted) Routes.DASHBOARD else Routes.ONBOARDING,
            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            composable(Routes.ONBOARDING) {
                OnboardingScreen(
                    onFinished = {
                        navController.navigate(Routes.DASHBOARD) {
                            popUpTo(Routes.ONBOARDING) { inclusive = true }
                        }
                    }
                )
            }

            composable(Routes.DASHBOARD) {
                DashboardScreen(
                    onCreateHabit = { navController.navigate(Routes.CREATE_HABIT) },
                    onOpenHabitDetail = { id -> navController.navigate("habit_detail/$id") },
                    onOpenAchievements = { navController.navigate(Routes.ACHIEVEMENTS) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenUpdates = { navController.navigate(Routes.SETTINGS_UPDATES) },
                    onOpenAssistant = { navController.navigate(Routes.ASSISTANT) }
                )
            }
            composable(Routes.ASSISTANT) {
                AssistantScreen(
                    onBack = { navController.popBackStack() },
                    onOpenHabit = { id -> navController.navigate("habit_detail/$id") },
                    onEditHabit = { id -> navController.navigate("edit_habit/$id") }
                )
            }

            composable(Routes.CALENDAR) {
                CalendarScreen(
                    onOpenHabitDetail = { id -> navController.navigate("habit_detail/$id") },
                    onOpenJournalForDate = { date -> navController.navigate("journal?date=$date") }
                )
            }

            composable(Routes.ANALYTICS) {
                AnalyticsScreen(
                    onOpenAchievements = { navController.navigate(Routes.ACHIEVEMENTS) },
                    onOpenHabitDetail = { id -> navController.navigate("habit_detail/$id") }
                )
            }

            composable(
                route = Routes.JOURNAL_DATE,
                arguments = listOf(navArgument("date") { type = NavType.StringType; nullable = true; defaultValue = null })
            ) { entry ->
                JournalScreen(
                    initialDateIso = entry.arguments?.getString("date"),
                    onOpenBackupSettings = { navController.navigate(Routes.SETTINGS_BACKUP) }
                )
            }
            composable(Routes.JOURNAL) {
                JournalScreen(
                    initialDateIso = null,
                    onOpenBackupSettings = { navController.navigate(Routes.SETTINGS_BACKUP) }
                )
            }

            composable(
                route = Routes.CHALLENGES_CODE,
                arguments = listOf(navArgument("inviteCode") { type = NavType.StringType; nullable = true; defaultValue = null })
            ) { entry ->
                ChallengesScreen(initialInviteCode = entry.arguments?.getString("inviteCode"))
            }
            composable(Routes.CHALLENGES) {
                ChallengesScreen(initialInviteCode = null)
            }

            composable(Routes.CREATE_HABIT) {
                CreateEditHabitScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.EDIT_HABIT,
                arguments = listOf(navArgument("habitId") { type = NavType.LongType })
            ) {
                CreateEditHabitScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.HABIT_DETAIL,
                arguments = listOf(navArgument("habitId") { type = NavType.LongType })
            ) {
                HabitDetailScreen(
                    onBack = { navController.popBackStack() },
                    onEdit = { id -> navController.navigate("edit_habit/$id") },
                    onOpenHistory = { id -> navController.navigate("habit_history/$id") }
                )
            }

            composable(
                route = Routes.HABIT_HISTORY,
                arguments = listOf(navArgument("habitId") { type = NavType.LongType })
            ) {
                HabitHistoryScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.ACHIEVEMENTS) {
                AchievementsScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenPrivacy = { navController.navigate(Routes.SETTINGS_PRIVACY) },
                    onOpenNotifications = { navController.navigate(Routes.SETTINGS_NOTIFICATIONS) },
                    onOpenBackup = { navController.navigate(Routes.SETTINGS_BACKUP) },
                    onOpenUpdates = { navController.navigate(Routes.SETTINGS_UPDATES) },
                    onOpenLegal = { doc -> navController.navigate("settings/legal/$doc") }
                )
            }

            composable(Routes.SETTINGS_PRIVACY) {
                PrivacySecurityScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SETTINGS_NOTIFICATIONS) {
                NotificationSettingsScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SETTINGS_BACKUP) {
                BackupRestoreScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SETTINGS_UPDATES) {
                AboutUpdatesScreen(onBack = { navController.popBackStack() })
            }

            composable(
                route = Routes.SETTINGS_LEGAL,
                arguments = listOf(navArgument("docType") { type = NavType.StringType })
            ) { entry ->
                LegalInfoScreen(
                    docType = entry.arguments?.getString("docType") ?: "help",
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
