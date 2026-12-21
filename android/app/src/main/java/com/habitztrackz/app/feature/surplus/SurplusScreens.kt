package com.habitztrackz.app.feature.surplus

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LocalDining
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitztrackz.app.core.apps.AppSpace
import com.habitztrackz.app.core.apps.NumberField
import com.habitztrackz.app.core.apps.TimeOfDayDialog
import com.habitztrackz.app.core.apps.formatMinutes
import com.habitztrackz.app.core.apps.rememberIs24Hour
import com.habitztrackz.app.core.components.CircularProgressRing
import com.habitztrackz.app.core.components.EmptyStateCard
import com.habitztrackz.app.core.components.HabitzCard
import com.habitztrackz.app.data.local.tools.SurplusProfileEntity
import com.habitztrackz.app.feature.workout.WorkoutMath
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

private val accent get() = AppSpace.SURPLUS.accent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SurplusScaffold(title: String, onOpenSettings: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                actions = { IconButton(onClick = onOpenSettings) { Icon(Icons.Rounded.Settings, contentDescription = "Settings") } }
            )
        },
        content = content
    )
}

// ------------------------------------------------------------------------------------------------ Today

@Composable
fun SurplusTodayScreen(onOpenPlan: () -> Unit, onOpenSettings: () -> Unit, viewModel: SurplusViewModel = hiltViewModel()) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val food by viewModel.todayFood.collectAsStateWithLifecycle()
    val weights by viewModel.weights.collectAsStateWithLifecycle()

    SurplusScaffold("Today's calories", onOpenSettings) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val p = profile
            if (p == null) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.LocalDining,
                        title = "Set up your calorie plan",
                        description = "Enter your age, height, weight and activity once. You'll get your daily calories and protein for gaining.",
                        actionLabel = "Set up plan",
                        onAction = onOpenPlan
                    )
                }
            } else {
                val plan = SurplusMath.plan(p)
                val eaten = food.sumOf { it.calories }
                val protein = food.sumOf { it.proteinG }
                item { CaloriesCard(plan, eaten, protein) }
            }
            item { QuickAddCard(onAdd = viewModel::addFood) }
            if (food.isNotEmpty()) {
                item { Text("Eaten today", style = MaterialTheme.typography.titleMedium) }
                items(food, key = { it.id }) { f ->
                    HabitzCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(f.name.ifBlank { "Food" }, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${f.calories} kcal · ${f.proteinG} g protein",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.deleteFood(f.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete ${f.name.ifBlank { "food" }}")
                            }
                        }
                    }
                }
            }
            item {
                WeighInCard(
                    todayKg = weights.firstOrNull { it.dateIso == viewModel.today.toString() }?.weightKg,
                    onSave = viewModel::logWeight
                )
            }
        }
    }
}

@Composable
private fun CaloriesCard(plan: SurplusPlan, eaten: Int, protein: Int) {
    HabitzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressRing(
                progress = (eaten.toFloat() / plan.target.coerceAtLeast(1)).coerceIn(0f, 1f),
                size = 104.dp,
                strokeWidth = 10.dp,
                accentColor = accent
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("%,d".format(eaten), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("of %,d".format(plan.target), style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                val left = plan.target - eaten
                Text(
                    if (left >= 0) "%,d kcal left".format(left) else "%,d kcal over".format(-left),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                Text("Protein $protein / ${plan.proteinG} g", style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(
                    progress = { (protein.toFloat() / plan.proteinG.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    color = accent,
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Aim for about ${plan.carbsG} g carbs and ${plan.fatG} g fat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickAddCard(onAdd: (String, Int, Int) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var kcal by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    HabitzCard {
        Text("Add food", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(60) },
            label = { Text("What (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(kcal, { kcal = it }, "Calories", Modifier.weight(1f), decimal = false, suffix = "kcal")
            NumberField(protein, { protein = it }, "Protein", Modifier.weight(1f), decimal = false, suffix = "g")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            listOf(100, 250, 500).forEach { add ->
                FilterChip(
                    selected = false,
                    onClick = { kcal = ((kcal.toIntOrNull() ?: 0) + add).toString() },
                    label = { Text("+$add kcal") }
                )
            }
        }
        Button(
            onClick = {
                onAdd(name, kcal.toIntOrNull() ?: 0, protein.toIntOrNull() ?: 0)
                name = ""; kcal = ""; protein = ""
            },
            enabled = (kcal.toIntOrNull() ?: 0) > 0 || (protein.toIntOrNull() ?: 0) > 0,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Add") }
    }
}

@Composable
private fun WeighInCard(todayKg: Double?, onSave: (Double) -> Unit) {
    var text by remember(todayKg) { mutableStateOf(todayKg?.let { WorkoutMath.formatKg(it) }.orEmpty()) }
    HabitzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.MonitorWeight, contentDescription = null, tint = accent)
            Spacer(Modifier.width(8.dp))
            Text("Today's weight", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (todayKg != null) Text("Saved", style = MaterialTheme.typography.labelMedium, color = accent)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            NumberField(text, { text = it }, "Weight", Modifier.weight(1f), suffix = "kg")
            Spacer(Modifier.width(8.dp))
            Button(onClick = { text.toDoubleOrNull()?.let(onSave) }, enabled = (text.toDoubleOrNull() ?: 0.0) in 20.0..400.0) {
                Text("Save")
            }
        }
        Text(
            "Weigh yourself in the morning, before eating, for a fair comparison.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

// ------------------------------------------------------------------------------------------------ Plan

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SurplusPlanScreen(onOpenSettings: () -> Unit, viewModel: SurplusViewModel = hiltViewModel()) {
    val saved by viewModel.profile.collectAsStateWithLifecycle()
    val reminder by viewModel.reminder.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var sex by rememberSaveable { mutableStateOf(Sex.MALE.name) }
    var age by rememberSaveable { mutableStateOf("") }
    var height by rememberSaveable { mutableStateOf("") }
    var weight by rememberSaveable { mutableStateOf("") }
    var activity by rememberSaveable { mutableStateOf(ActivityLevel.MODERATE.name) }
    var goal by rememberSaveable { mutableStateOf(SurplusGoal.LEAN_BULK.name) }
    var custom by rememberSaveable { mutableStateOf("300") }
    var protein by rememberSaveable { mutableStateOf("2.0") }
    var loaded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(saved) {
        val p = saved
        if (p != null && !loaded) {
            sex = p.sex; age = p.age.toString(); height = WorkoutMath.formatKg(p.heightCm); weight = WorkoutMath.formatKg(p.weightKg)
            activity = p.activity; goal = p.goal; custom = p.customSurplus.toString(); protein = p.proteinPerKg.toString()
            loaded = true
        }
    }

    val draft = run {
        val a = age.toIntOrNull(); val h = height.toDoubleOrNull(); val w = weight.toDoubleOrNull()
        if (a != null && a in 13..100 && h != null && h in 100.0..250.0 && w != null && w in 25.0..400.0) {
            SurplusProfileEntity(
                sex = sex, age = a, heightCm = h, weightKg = w, activity = activity, goal = goal,
                customSurplus = custom.toIntOrNull() ?: 300, proteinPerKg = (protein.toDoubleOrNull() ?: 2.0).coerceIn(1.0, 3.5)
            )
        } else null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Calorie plan") },
                actions = { IconButton(onClick = onOpenSettings) { Icon(Icons.Rounded.Settings, contentDescription = "Settings") } }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                HabitzCard {
                    Text("About you", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        Sex.entries.forEach { s ->
                            FilterChip(selected = sex == s.name, onClick = { sex = s.name }, label = { Text(s.label) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField(age, { age = it }, "Age", Modifier.weight(1f), decimal = false)
                        NumberField(height, { height = it }, "Height", Modifier.weight(1f), suffix = "cm")
                        NumberField(weight, { weight = it }, "Weight", Modifier.weight(1f), suffix = "kg")
                    }
                }
            }
            item {
                HabitzCard {
                    Text("How active are you?", style = MaterialTheme.typography.titleMedium)
                    ActivityLevel.entries.forEach { level ->
                        ChoiceRow(level.label, level.detail, activity == level.name) { activity = level.name }
                    }
                }
            }
            item {
                HabitzCard {
                    Text("Goal", style = MaterialTheme.typography.titleMedium)
                    SurplusGoal.entries.forEach { g ->
                        ChoiceRow(g.label, g.detail, goal == g.name) { goal = g.name }
                    }
                    if (goal == SurplusGoal.CUSTOM.name) {
                        NumberField(custom, { custom = it }, "Surplus per day", Modifier.fillMaxWidth(), decimal = false, suffix = "kcal")
                    }
                    Spacer(Modifier.height(8.dp))
                    NumberField(protein, { protein = it }, "Protein per kg of body weight", Modifier.fillMaxWidth(), suffix = "g/kg")
                    Text(
                        "1.6–2.2 g/kg is the usual range for building muscle.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                if (draft == null) {
                    HabitzCard {
                        Text(
                            "Enter your age, height and weight to see your numbers.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    PlanResultCard(SurplusMath.plan(draft))
                }
            }
            item {
                Button(
                    onClick = {
                        draft?.let {
                            viewModel.saveProfile(it)
                            scope.launch { snackbar.showSnackbar("Plan saved") }
                        }
                    },
                    enabled = draft != null,
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) { Text(if (saved == null) "Save plan" else "Update plan") }
            }
            item { WeighInReminderCard(reminder, viewModel::setReminder) }
        }
    }
}

@Composable
private fun ChoiceRow(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f).padding(vertical = 2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlanResultCard(plan: SurplusPlan) {
    HabitzCard(containerColor = accent.copy(alpha = 0.12f)) {
        Text("Eat about", style = MaterialTheme.typography.labelLarge)
        Text("%,d kcal a day".format(plan.target), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Maintenance %,d + surplus %+d · resting %,d".format(plan.maintenance, plan.surplus, plan.bmr),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MacroValue("Protein", plan.proteinG)
            MacroValue("Carbs", plan.carbsG)
            MacroValue("Fat", plan.fatG)
        }
        if (plan.surplus != 0) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Expected change: about %+.2f kg a week.".format(plan.weeklyGainKg),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun MacroValue(label: String, grams: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$grams g", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WeighInReminderCard(reminder: WeighInReminder, onChange: (Boolean, Int) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val is24 = rememberIs24Hour()
    HabitzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Morning weigh-in reminder", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (reminder.on) "Every day at ${formatMinutes(reminder.minutes, is24)}, unless you've already logged" else "Off",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = reminder.on, onCheckedChange = { onChange(it, reminder.minutes) })
        }
        if (reminder.on) TextButton(onClick = { picking = true }) { Text("Change time") }
    }
    if (picking) {
        TimeOfDayDialog(reminder.minutes, onDismiss = { picking = false }) { m ->
            picking = false
            onChange(true, m)
        }
    }
}

// ------------------------------------------------------------------------------------------------ Progress

@Composable
fun SurplusProgressScreen(onOpenSettings: () -> Unit, viewModel: SurplusViewModel = hiltViewModel()) {
    val weights by viewModel.weights.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val goal = profile?.let(SurplusMath::goal) ?: SurplusGoal.LEAN_BULK
    val trend = SurplusMath.trend(weights, goal, viewModel.today)
    val dateFormat = remember { DateTimeFormatter.ofPattern("EEE, d MMM") }

    SurplusScaffold("Progress", onOpenSettings) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                HabitzCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TrendValue("Latest", trend.latestKg?.let { "${WorkoutMath.formatKg(it)} kg" } ?: "–")
                        TrendValue("7-day average", trend.averageThisWeek?.let { "%.1f kg".format(it) } ?: "–")
                        TrendValue("This week", trend.weeklyChangeKg?.let { "%+.2f kg".format(it) } ?: "–")
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(trend.advice, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (weights.size >= 2) item { HabitzCard { WeightChart(weights.takeLast(60).map { it.weightKg }) } }
            if (weights.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.MonitorWeight,
                        title = "No weigh-ins yet",
                        description = "Log your weight on the Today tab each morning to see your trend here."
                    )
                }
            } else {
                item { Text("Weigh-ins", style = MaterialTheme.typography.titleMedium) }
                items(weights.reversed(), key = { it.dateIso }) { w ->
                    HabitzCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val label = runCatching { LocalDate.parse(w.dateIso).format(dateFormat) }.getOrDefault(w.dateIso)
                            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text("${WorkoutMath.formatKg(w.weightKg)} kg", style = MaterialTheme.typography.titleSmall)
                            IconButton(onClick = { viewModel.deleteWeight(w.dateIso) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete weigh-in of $label")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrendValue(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WeightChart(values: List<Double>) {
    val min = values.min()
    val max = values.max()
    val range = (max - min).takeIf { abs(it) > 0.01 } ?: 1.0
    val lineColor = accent
    Text(
        "Last ${values.size} weigh-ins · ${WorkoutMath.formatKg((min * 10).roundToInt() / 10.0)}–${WorkoutMath.formatKg((max * 10).roundToInt() / 10.0)} kg",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(8.dp))
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        val stepX = if (values.size > 1) size.width / (values.size - 1) else 0f
        fun point(i: Int) = Offset(i * stepX, (size.height - ((values[i] - min) / range * size.height)).toFloat())
        for (i in 1 until values.size) {
            drawLine(lineColor, point(i - 1), point(i), strokeWidth = 5f, cap = StrokeCap.Round)
        }
        values.indices.forEach { drawCircle(lineColor, radius = 6f, center = point(it), style = Stroke(width = 4f)) }
    }
}
