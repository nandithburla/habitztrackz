package com.habitztrackz.app.core.navigation

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalDining
import androidx.compose.material.icons.rounded.ViewWeek
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import com.habitztrackz.app.core.apps.AppSpace
import com.habitztrackz.app.core.apps.AppSwitcherBar
import com.habitztrackz.app.core.apps.ToolSettings
import com.habitztrackz.app.feature.surplus.SurplusPlanScreen
import com.habitztrackz.app.feature.surplus.SurplusProgressScreen
import com.habitztrackz.app.feature.surplus.SurplusTodayScreen
import com.habitztrackz.app.feature.workout.WorkoutHistoryScreen
import com.habitztrackz.app.feature.workout.WorkoutSessionScreen
import com.habitztrackz.app.feature.workout.WorkoutSplitScreen
import com.habitztrackz.app.feature.workout.WorkoutTodayScreen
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
import androidx.compose.runtime.setValue
import com.habitztrackz.app.alarm.PermissionSetup
import com.habitztrackz.app.alarm.PermissionSetupDialog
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
import com.habitztrackz.app.feature.coach.CoachAssistantScreen
import com.habitztrackz.app.feature.achievements.AchievementsScreen
import com.habitztrackz.app.feature.analytics.AnalyticsScreen
import com.habitztrackz.app.feature.calendar.CalendarScreen
import com.habitztrackz.app.feature.challenges.ChallengesScreen
import com.habitztrackz.app.feature.dashboard.DashboardScreen
import com.habitztrackz.app.feature.habit.CreateEditHabitScreen
import com.habitztrackz.app.feature.habit.HabitDetailScreen
import com.habitztrackz.app.feature.habit.HabitHistoryScreen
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

    const val SURPLUS_TODAY = "surplus/today"
    const val SURPLUS_PLAN = "surplus/plan"
    const val SURPLUS_PROGRESS = "surplus/progress"
    const val WORKOUT_TODAY = "workout/today"
    const val WORKOUT_SPLIT = "workout/split"
    const val WORKOUT_HISTORY = "workout/history"
    const val WORKOUT_SESSION = "workout/session/{sessionId}"
    const val SURPLUS_ASSISTANT = "surplus/assistant?app={app}"
    const val WORKOUT_ASSISTANT = "workout/assistant?app={app}"
}

private data class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

/** Each app has its own bottom tabs; the first tab is where the app opens. */
private val appTabs: Map<AppSpace, List<BottomNavTab>> = mapOf(
    AppSpace.HABITS to listOf(
        BottomNavTab(Routes.DASHBOARD, "Today", Icons.Rounded.CheckCircle),
        BottomNavTab(Routes.CALENDAR, "Calendar", Icons.Rounded.CalendarMonth),
        BottomNavTab(Routes.ANALYTICS, "Insights", Icons.Rounded.AutoGraph),
        BottomNavTab(Routes.CHALLENGES, "Compete", Icons.Rounded.Groups)
    ),
    AppSpace.SURPLUS to listOf(
        BottomNavTab(Routes.SURPLUS_TODAY, "Today", Icons.Rounded.LocalDining),
        BottomNavTab(Routes.SURPLUS_PLAN, "Plan", Icons.Rounded.Calculate),
        BottomNavTab(Routes.SURPLUS_PROGRESS, "Progress", Icons.AutoMirrored.Rounded.ShowChart)
    ),
    AppSpace.WORKOUT to listOf(
        BottomNavTab(Routes.WORKOUT_TODAY, "Today", Icons.Rounded.FitnessCenter),
        BottomNavTab(Routes.WORKOUT_SPLIT, "Split", Icons.Rounded.ViewWeek),
        BottomNavTab(Routes.WORKOUT_HISTORY, "History", Icons.Rounded.History)
    )
)

/** Which app a screen belongs to; shared screens such as Settings count as the habit tracker's. */
private fun appOf(route: String?): AppSpace = when {
    route == null -> AppSpace.HABITS
    route.startsWith("surplus/") -> AppSpace.SURPLUS
    route.startsWith("workout/") -> AppSpace.WORKOUT
    else -> AppSpace.HABITS
}

@Composable
fun HabitzRootScaffold(
    onboardingCompleted: Boolean,
    initialDeepLink: String?,
    onDeepLinkConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // Ask for every reminder/alarm permission once, the first time the app opens after onboarding.
    val setupContext = androidx.compose.ui.platform.LocalContext.current
    var showPermissionSetup by androidx.compose.runtime.remember(onboardingCompleted) {
        androidx.compose.runtime.mutableStateOf(
            onboardingCompleted && !PermissionSetup.wasAsked(setupContext) && PermissionSetup.anythingMissing(setupContext)
        )
    }
    val toolSettings = remember { ToolSettings(setupContext.applicationContext) }
    // Decided once per launch: reopen the app used last. (A changing start screen would reset the navigation.)
    val startRoute = remember(onboardingCompleted) {
        if (onboardingCompleted) appTabs.getValue(toolSettings.lastApp).first().route else Routes.ONBOARDING
    }
    val currentApp = appOf(currentRoute)
    val tabs = appTabs.getValue(currentApp)
    val showBottomBar = currentRoute in appTabs.values.flatten().map { it.route } + Routes.CHALLENGES_CODE
    // Remember the last tab used in each app, so switching back returns there.
    val lastTab = remember { mutableMapOf<AppSpace, String>() }
    LaunchedEffect(currentRoute) {
        if (showBottomBar && currentRoute != null) {
            lastTab[currentApp] = if (currentRoute == Routes.CHALLENGES_CODE) Routes.CHALLENGES else currentRoute
            toolSettings.lastApp = currentApp
        }
    }
    fun switchTo(app: AppSpace) {
        val target = lastTab[app] ?: appTabs.getValue(app).first().route
        navController.navigate(target) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }


    if (showPermissionSetup) {
        PermissionSetupDialog(onFinish = {
            PermissionSetup.markAsked(setupContext)
            showPermissionSetup = false
        })
    }

    LaunchedEffect(initialDeepLink, onboardingCompleted) {
        if (!onboardingCompleted || initialDeepLink.isNullOrBlank()) return@LaunchedEffect
        val uri = runCatching { Uri.parse(initialDeepLink) }.getOrNull()
        if (uri != null && uri.scheme == "habitztrackz") {
            when (uri.host) {
                // Notifications of each app open that app.
                "app" -> AppSpace.fromId(uri.pathSegments.firstOrNull())?.let { app ->
                    if (app != appOf(navController.currentDestination?.route)) switchTo(app)
                }
                "habit" -> {
                    val id = uri.pathSegments.firstOrNull()?.toLongOrNull()
                    if (id != null) navController.navigate("habit_detail/$id")
                }
                "challenge" -> {
                    val code = uri.pathSegments.getOrNull(1)
                    if (!code.isNullOrBlank()) navController.navigate("challenges?inviteCode=$code")
                }
            }
            onDeepLinkConsumed()
        }
    }

    Scaffold(
        topBar = {
            if (showBottomBar) AppSwitcherBar(current = currentApp, onSwitch = ::switchTo)
        },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    tabs.forEach { tab ->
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
            startDestination = startRoute,
            // With the app switcher on top, the screens below must not add the status bar height again.
            modifier = Modifier
                .padding(top = if (showBottomBar) innerPadding.calculateTopPadding() else 0.dp, bottom = innerPadding.calculateBottomPadding())
                .then(if (showBottomBar) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)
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
                    onOpenAssistant = { navController.navigate(Routes.ASSISTANT) },
                    onEditHabit = { id -> navController.navigate("edit_habit/$id") },
                    onOpenHistory = { id -> navController.navigate("habit_history/$id") }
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
                    onOpenHabitDetail = { id -> navController.navigate("habit_detail/$id") }
                )
            }

            composable(Routes.ANALYTICS) {
                AnalyticsScreen(
                    onOpenAchievements = { navController.navigate(Routes.ACHIEVEMENTS) },
                    onOpenHabitDetail = { id -> navController.navigate("habit_detail/$id") }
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

            composable(Routes.SURPLUS_TODAY) {
                SurplusTodayScreen(
                    onOpenPlan = { switchTab(navController, Routes.SURPLUS_PLAN) },
                    onOpenAssistant = { navController.navigate("surplus/assistant?app=surplus") },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                )
            }
            composable(Routes.SURPLUS_PLAN) {
                SurplusPlanScreen(onOpenSettings = { navController.navigate(Routes.SETTINGS) })
            }
            composable(Routes.SURPLUS_PROGRESS) {
                SurplusProgressScreen(onOpenSettings = { navController.navigate(Routes.SETTINGS) })
            }
            composable(Routes.WORKOUT_TODAY) {
                WorkoutTodayScreen(
                    onOpenSession = { id -> navController.navigate("workout/session/$id") },
                    onOpenSplit = { switchTab(navController, Routes.WORKOUT_SPLIT) },
                    onOpenAssistant = { navController.navigate("workout/assistant?app=workout") },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                )
            }
            composable(Routes.WORKOUT_SPLIT) {
                WorkoutSplitScreen(onOpenSettings = { navController.navigate(Routes.SETTINGS) })
            }
            composable(Routes.WORKOUT_HISTORY) {
                WorkoutHistoryScreen(
                    onOpenSession = { id -> navController.navigate("workout/session/$id") },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                )
            }
            composable(
                route = Routes.WORKOUT_SESSION,
                arguments = listOf(navArgument("sessionId") { type = NavType.LongType })
            ) {
                WorkoutSessionScreen(onBack = { navController.popBackStack() })
            }

            listOf(Routes.SURPLUS_ASSISTANT to AppSpace.SURPLUS, Routes.WORKOUT_ASSISTANT to AppSpace.WORKOUT).forEach { (route, app) ->
                composable(route, arguments = listOf(navArgument("app") { type = NavType.StringType; defaultValue = app.id })) {
                    CoachAssistantScreen(onBack = { navController.popBackStack() })
                }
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
                AboutUpdatesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenLicences = { navController.navigate("settings/legal/licences") }
                )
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

/** Moves to another bottom tab of the same app, the way tapping the tab does. */
private fun switchTab(navController: androidx.navigation.NavHostController, route: String) {
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
