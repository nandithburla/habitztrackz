package com.habitztrackz.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment as GlanceAlignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column as GlanceColumn
import androidx.glance.layout.Row as GlanceRow
import androidx.glance.layout.Spacer as GlanceSpacer
import androidx.glance.layout.fillMaxSize as glanceFillMaxSize
import androidx.glance.layout.fillMaxWidth as glanceFillMaxWidth
import androidx.glance.layout.height as glanceHeight
import androidx.glance.layout.padding as glancePadding
import androidx.glance.layout.width as glanceWidth
import androidx.glance.text.FontWeight
import androidx.glance.text.Text as GlanceText
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.habitztrackz.app.MainActivity
import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.core.security.BiometricAuthManager
import com.habitztrackz.app.data.datastore.UserPreferencesRepository
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.mapper.toDomain
import com.habitztrackz.app.data.repository.HabitRepository
import com.habitztrackz.app.domain.engine.ScheduleEngine
import com.habitztrackz.app.domain.engine.StreakEngine
import com.habitztrackz.app.domain.model.HabitStatus
import com.habitztrackz.app.domain.model.HabitType
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun database(): HabitzDatabase
    fun habitRepository(): HabitRepository
    fun preferencesRepository(): UserPreferencesRepository
    fun biometricAuthManager(): BiometricAuthManager
}

data class WidgetHabitRow(
    val id: Long,
    val name: String,
    val progressLabel: String,
    val isCompleted: Boolean,
    val isMeasurable: Boolean
)

data class WidgetSnapshot(
    val isLocked: Boolean,
    val completedCount: Int,
    val totalScheduled: Int,
    val bestStreak: Int,
    val rows: List<WidgetHabitRow>
)

private val KEY_HABIT_ID = ActionParameters.Key<Long>("habit_id")
private val KEY_INCREMENT_ONLY = ActionParameters.Key<Boolean>("increment_only")

private suspend fun loadWidgetSnapshot(context: Context, pendingOnly: Boolean = false): WidgetSnapshot {
    val ep = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
    val prefs = ep.preferencesRepository().getSnapshot()
    val locked = !ep.biometricAuthManager().widgetContentVisible(prefs.biometricLockEnabled)
    if (locked) {
        return WidgetSnapshot(isLocked = true, 0, 0, 0, emptyList())
    }

    val db = ep.database()
    val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
    val habits = db.habitDao().getAllHabits().map { it.toDomain() }.filter { !it.isArchived && !it.isPaused }
    val versionsByHabit = db.habitScheduleDao().getAllVersions().map { it.toDomain() }.groupBy { it.habitId }
    val allRecords = db.habitRecordDao().getAllRecords().map { it.toDomain() }
    val recordsByHabit = allRecords.groupBy { it.habitId }

    var completed = 0
    var scheduledTotal = 0
    var bestStreak = 0
    val rows = mutableListOf<WidgetHabitRow>()

    for (habit in habits) {
        val versions = versionsByHabit[habit.id].orEmpty()
        if (!ScheduleEngine.isScheduledOn(habit, versions, today)) continue
        scheduledTotal++
        val records = recordsByHabit[habit.id].orEmpty()
        val todayRec = records.firstOrNull { it.date == today }
        val status = ScheduleEngine.evaluateStatus(habit, versions, todayRec, today, today)
        val isDone = status == HabitStatus.COMPLETED
        if (isDone) completed++

        val streak = StreakEngine.calculateStreak(habit, versions, records, today, prefs.firstDayOfWeek).currentStreak
        if (streak > bestStreak) bestStreak = streak

        if (!pendingOnly || !isDone) {
            val progText = when (habit.type) {
                HabitType.YES_NO, HabitType.QUIT_AVOID -> if (isDone) "Done" else "Pending"
                HabitType.NUMERICAL, HabitType.DURATION, HabitType.LIMIT -> {
                    val cur = todayRec?.progressValue ?: 0.0
                    val fmtCur = if (cur % 1.0 == 0.0) cur.toInt().toString() else String.format("%.1f", cur)
                    val fmtTarget = if (habit.targetValue % 1.0 == 0.0) habit.targetValue.toInt().toString() else String.format("%.1f", habit.targetValue)
                    "$fmtCur / $fmtTarget ${habit.unit}".trim()
                }
            }
            rows.add(
                WidgetHabitRow(
                    id = habit.id,
                    name = habit.name,
                    progressLabel = progText,
                    isCompleted = isDone,
                    isMeasurable = habit.type == HabitType.NUMERICAL || habit.type == HabitType.DURATION
                )
            )
        }
    }

    return WidgetSnapshot(
        isLocked = false,
        completedCount = completed,
        totalScheduled = scheduledTotal,
        bestStreak = bestStreak,
        rows = rows
    )
}

class WidgetHabitActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val habitId = parameters[KEY_HABIT_ID] ?: return
        val incrementOnly = parameters[KEY_INCREMENT_ONLY] ?: false
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        val prefs = ep.preferencesRepository().getSnapshot()
        if (!ep.biometricAuthManager().widgetContentVisible(prefs.biometricLockEnabled)) return

        val repo = ep.habitRepository()
        val today = HabitDayClock.currentHabitDate(prefs.dayStartHour, prefs.dayStartMinute)
        val habit = repo.getHabitById(habitId) ?: return
        if (incrementOnly) {
            repo.incrementHabitProgress(habitId, today, 1.0)
        } else {
            val existing = ep.database().habitRecordDao().getRecord(habitId, today.toString())?.toDomain()
            if (existing?.status == HabitStatus.COMPLETED) {
                repo.resetRecordForDate(habitId, today)
            } else {
                repo.updateHabitProgress(habitId, today, habit.targetValue, explicitComplete = true)
            }
        }
        repo.evaluateChallengesAndAchievements(today)
        WidgetRefreshHelper.refreshAll(context)
    }
}

class SmallHabitWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefsSp = context.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val pendingOnly = prefsSp.getBoolean("pending_only_$appWidgetId", false)
        val snapshot = loadWidgetSnapshot(context, pendingOnly)

        provideContent {
            GlanceTheme {
                if (snapshot.isLocked) {
                    LockedWidgetCard()
                } else {
                    val pct = if (snapshot.totalScheduled == 0) 0 else (snapshot.completedCount * 100 / snapshot.totalScheduled)
                    GlanceColumn(
                        modifier = GlanceModifier
                            .glanceFillMaxSize()
                            .background(ColorProvider(Color(0xFF0E1F1C)))
                            .cornerRadius(18.dp)
                            .glancePadding(12.dp)
                            .clickable(actionStartActivity<MainActivity>())
                    ) {
                        GlanceRow(
                            modifier = GlanceModifier.glanceFillMaxWidth(),
                            verticalAlignment = GlanceAlignment.CenterVertically
                        ) {
                            GlanceText(
                                text = "Today",
                                style = TextStyle(color = ColorProvider(Color(0xFF94A8A2)), fontSize = 12.sp)
                            )
                            GlanceSpacer(GlanceModifier.defaultWeight())
                            GlanceText(
                                text = "🔥 ${snapshot.bestStreak}",
                                style = TextStyle(color = ColorProvider(Color(0xFFFBBF24)), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            )
                        }
                        GlanceSpacer(GlanceModifier.glanceHeight(4.dp))
                        GlanceText(
                            text = "$pct%",
                            style = TextStyle(color = ColorProvider(Color(0xFF2DD4BF)), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        )
                        GlanceText(
                            text = "${snapshot.completedCount} of ${snapshot.totalScheduled} done",
                            style = TextStyle(color = ColorProvider(Color(0xFFECF2F0)), fontSize = 12.sp)
                        )
                        GlanceSpacer(GlanceModifier.glanceHeight(8.dp))
                        snapshot.rows.take(2).forEach { row ->
                            GlanceRow(
                                modifier = GlanceModifier
                                    .glanceFillMaxWidth()
                                    .glancePadding(vertical = 3.dp)
                                    .clickable(
                                        actionRunCallback<WidgetHabitActionCallback>(
                                            actionParametersOf(KEY_HABIT_ID to row.id, KEY_INCREMENT_ONLY to false)
                                        )
                                    ),
                                verticalAlignment = GlanceAlignment.CenterVertically
                            ) {
                                GlanceText(
                                    text = if (row.isCompleted) "✓" else "○",
                                    style = TextStyle(
                                        color = ColorProvider(if (row.isCompleted) Color(0xFF34D399) else Color(0xFF94A8A2)),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                GlanceSpacer(GlanceModifier.glanceWidth(6.dp))
                                GlanceText(
                                    text = row.name,
                                    maxLines = 1,
                                    style = TextStyle(color = ColorProvider(Color(0xFFECF2F0)), fontSize = 12.sp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

class LargeHabitWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefsSp = context.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val pendingOnly = prefsSp.getBoolean("pending_only_$appWidgetId", false)
        val snapshot = loadWidgetSnapshot(context, pendingOnly)

        provideContent {
            GlanceTheme {
                if (snapshot.isLocked) {
                    LockedWidgetCard()
                } else {
                    val pct = if (snapshot.totalScheduled == 0) 0 else (snapshot.completedCount * 100 / snapshot.totalScheduled)
                    GlanceColumn(
                        modifier = GlanceModifier
                            .glanceFillMaxSize()
                            .background(ColorProvider(Color(0xFF141A1F)))
                            .cornerRadius(20.dp)
                            .glancePadding(14.dp)
                    ) {
                        GlanceRow(
                            modifier = GlanceModifier
                                .glanceFillMaxWidth()
                                .clickable(actionStartActivity<MainActivity>()),
                            verticalAlignment = GlanceAlignment.CenterVertically
                        ) {
                            GlanceColumn {
                                GlanceText(
                                    text = "HabitzTrackz",
                                    style = TextStyle(color = ColorProvider(Color(0xFF2DD4BF)), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                )
                                GlanceText(
                                    text = "${snapshot.completedCount}/${snapshot.totalScheduled} completed ($pct%)",
                                    style = TextStyle(color = ColorProvider(Color(0xFF94A8A2)), fontSize = 11.sp)
                                )
                            }
                            GlanceSpacer(GlanceModifier.defaultWeight())
                            GlanceText(
                                text = "🔥 ${snapshot.bestStreak}",
                                style = TextStyle(color = ColorProvider(Color(0xFFFBBF24)), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            )
                        }
                        GlanceSpacer(GlanceModifier.glanceHeight(8.dp))
                        if (snapshot.rows.isEmpty()) {
                            Box(
                                modifier = GlanceModifier.glanceFillMaxSize().clickable(actionStartActivity<MainActivity>()),
                                contentAlignment = GlanceAlignment.Center
                            ) {
                                GlanceText(
                                    text = "No habits to show · Tap to open",
                                    style = TextStyle(color = ColorProvider(Color(0xFF94A8A2)), fontSize = 12.sp)
                                )
                            }
                        } else {
                            LazyColumn(modifier = GlanceModifier.glanceFillMaxSize()) {
                                items(snapshot.rows, itemId = { it.id }) { row ->
                                    GlanceRow(
                                        modifier = GlanceModifier
                                            .glanceFillMaxWidth()
                                            .glancePadding(vertical = 5.dp),
                                        verticalAlignment = GlanceAlignment.CenterVertically
                                    ) {
                                        GlanceText(
                                            text = if (row.isCompleted) "✓" else "○",
                                            modifier = GlanceModifier
                                                .glancePadding(end = 8.dp)
                                                .clickable(
                                                    actionRunCallback<WidgetHabitActionCallback>(
                                                        actionParametersOf(KEY_HABIT_ID to row.id, KEY_INCREMENT_ONLY to false)
                                                    )
                                                ),
                                            style = TextStyle(
                                                color = ColorProvider(if (row.isCompleted) Color(0xFF34D399) else Color(0xFF94A8A2)),
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                        GlanceColumn(modifier = GlanceModifier.defaultWeight()) {
                                            GlanceText(
                                                text = row.name,
                                                maxLines = 1,
                                                style = TextStyle(color = ColorProvider(Color(0xFFECF2F0)), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                            )
                                            GlanceText(
                                                text = row.progressLabel,
                                                style = TextStyle(color = ColorProvider(Color(0xFF94A8A2)), fontSize = 11.sp)
                                            )
                                        }
                                        if (row.isMeasurable && !row.isCompleted) {
                                            GlanceText(
                                                text = " +1 ",
                                                modifier = GlanceModifier
                                                    .background(ColorProvider(Color(0xFF115E59)))
                                                    .cornerRadius(8.dp)
                                                    .glancePadding(horizontal = 8.dp, vertical = 4.dp)
                                                    .clickable(
                                                        actionRunCallback<WidgetHabitActionCallback>(
                                                            actionParametersOf(KEY_HABIT_ID to row.id, KEY_INCREMENT_ONLY to true)
                                                        )
                                                    ),
                                                style = TextStyle(color = ColorProvider(Color(0xFF2DD4BF)), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
    }
}

@Composable
private fun LockedWidgetCard() {
    Box(
        modifier = GlanceModifier
            .glanceFillMaxSize()
            .background(ColorProvider(Color(0xFF0E1F1C)))
            .cornerRadius(18.dp)
            .glancePadding(16.dp)
            .clickable(actionStartActivity<MainActivity>()),
        contentAlignment = GlanceAlignment.Center
    ) {
        GlanceColumn(horizontalAlignment = GlanceAlignment.CenterHorizontally) {
            GlanceText(
                text = "🔒 HabitzTrackz",
                style = TextStyle(color = ColorProvider(Color(0xFF2DD4BF)), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            )
            GlanceSpacer(GlanceModifier.glanceHeight(4.dp))
            GlanceText(
                text = "App locked · Tap to unlock",
                style = TextStyle(color = ColorProvider(Color(0xFF94A8A2)), fontSize = 12.sp)
            )
        }
    }
}

class SmallHabitWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SmallHabitWidget()
}

class LargeHabitWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LargeHabitWidget()
}

object WidgetRefreshHelper {
    fun refreshAll(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                SmallHabitWidget().updateAll(context)
                LargeHabitWidget().updateAll(context)
            }
        }
    }
}

class HabitWidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        setResult(RESULT_CANCELED)
        val prefs = getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)

        setContent {
            MaterialTheme {
                var pendingOnly by remember { mutableStateOf(prefs.getBoolean("pending_only_$appWidgetId", false)) }
                var themeChoice by remember { mutableStateOf(prefs.getString("theme_$appWidgetId", "DARK") ?: "DARK") }

                Scaffold { pad ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(pad)
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text("Configure HabitzTrackz Widget", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Customize what this widget displays on your home screen. When biometric lock is enabled, widgets always hide private habit names while locked.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Show pending habits only")
                            Switch(checked = pendingOnly, onCheckedChange = { pendingOnly = it })
                        }
                        Text("Appearance", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("DARK", "LIGHT", "SYSTEM").forEach { option ->
                                FilterChip(
                                    selected = themeChoice == option,
                                    onClick = { themeChoice = option },
                                    label = { Text(option) }
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            onClick = {
                                prefs.edit()
                                    .putBoolean("pending_only_$appWidgetId", pendingOnly)
                                    .putString("theme_$appWidgetId", themeChoice)
                                    .apply()
                                WidgetRefreshHelper.refreshAll(this@HabitWidgetConfigActivity)
                                val resultIntent = Intent().apply {
                                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                                }
                                setResult(RESULT_OK, resultIntent)
                                finish()
                            }
                        ) {
                            Text("Save Widget")
                        }
                    }
                }
            }
        }
    }
}
