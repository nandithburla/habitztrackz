package com.habitztrackz.app.feature.workout

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.core.apps.RestTimer
import com.habitztrackz.app.core.apps.RestTimerState
import com.habitztrackz.app.core.apps.ToolReminderScheduler
import com.habitztrackz.app.core.apps.ToolSettings
import com.habitztrackz.app.data.coach.CoachRepository
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.tools.WorkoutDayEntity
import com.habitztrackz.app.data.local.tools.WorkoutExerciseEntity
import com.habitztrackz.app.data.local.tools.WorkoutSessionEntity
import com.habitztrackz.app.data.local.tools.WorkoutSetEntity
import androidx.room.withTransaction
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DayPlan(val day: WorkoutDayEntity, val exercises: List<WorkoutExerciseEntity>) {
    val weekdays: Set<Int> get() = WorkoutMath.weekdaysOf(day.weekdays)
}

data class SessionSummary(val session: WorkoutSessionEntity, val setCount: Int, val volumeKg: Double, val exercises: Int)

/** One muscle's sets this week against its weekly target. */
data class MuscleSets(val muscle: String, val done: Int, val target: Int)

data class WorkoutReminder(val on: Boolean, val minutes: Int)

@HiltViewModel
class WorkoutViewModel @Inject constructor(
    private val db: HabitzDatabase,
    private val settings: ToolSettings,
    private val scheduler: ToolReminderScheduler,
    coach: CoachRepository
) : ViewModel() {
    private val dao = db.workoutDao()
    val today: LocalDate = LocalDate.now()

    init {
        viewModelScope.launch { seedIfNeeded() }
    }

    val days: StateFlow<List<DayPlan>> = combine(dao.observeDays(), dao.observeExercises()) { days, exercises ->
        val byDay = exercises.groupBy { it.dayId }
        days.map { DayPlan(it, byDay[it.id].orEmpty()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sessions: StateFlow<List<SessionSummary>> = combine(dao.observeSessions(), dao.observeAllSets()) { sessions, sets ->
        val bySession = sets.groupBy { it.sessionId }
        sessions.map { s ->
            val own = bySession[s.id].orEmpty()
            SessionSummary(s, WorkoutMath.countSets(own), WorkoutMath.volume(own), own.map { it.exerciseName.lowercase() }.distinct().size)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personalBests: StateFlow<List<PersonalBest>> = dao.observeAllSets()
        .map { WorkoutMath.personalBests(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Sets per muscle this week; empty until a plan with weekly targets is imported. */
    val weekSets: StateFlow<List<MuscleSets>> = combine(
        coach.observePlan(), dao.observeSessions(), dao.observeAllSets(), dao.observeExercises()
    ) { plan, sessions, sets, exercises ->
        val done = CoachRepository.weekMuscleSets(today, sessions, sets, exercises)
        plan?.workout?.weeklySets.orEmpty().map { (muscle, target) -> MuscleSets(muscle, done[muscle.lowercase()] ?: 0, target) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** The last weight per exercise (lowercase name) as written, e.g. "7th tile". */
    val lastWeights: StateFlow<Map<String, String>> = dao.observeAllSets().map { sets ->
        sets.filter { !it.isDrop }.groupBy { it.exerciseName.trim().lowercase() }.mapValues { (_, own) ->
            val newest = own.maxBy { it.createdAtEpochMs }.sessionId
            WorkoutMath.weightText(own.filter { it.sessionId == newest }.maxBy { WorkoutMath.loadOf(it).value })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** Exercises ready for more weight, and ones that are stuck. */
    val nextSteps: StateFlow<List<WorkoutMath.NextStep>> = combine(
        dao.observeExercises(), dao.observeSessions(), dao.observeAllSets()
    ) { exercises, sessions, sets ->
        val order = sessions.sortedByDescending { it.startedAtEpochMs }.map { it.id }
        val byName = sets.groupBy { it.exerciseName.trim().lowercase() }
        exercises.distinctBy { it.name.trim().lowercase() }.mapNotNull { e ->
            val bySession = byName[e.name.trim().lowercase()].orEmpty().groupBy { it.sessionId }
            WorkoutMath.nextStep(e.name, e.targetSets, e.targetReps, order.mapNotNull { bySession[it] })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reminder: StateFlow<WorkoutReminder> = settings.changes()
        .map { WorkoutReminder(settings.workoutReminderOn, settings.workoutReminderMinutes) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WorkoutReminder(settings.workoutReminderOn, settings.workoutReminderMinutes))

    private suspend fun seedIfNeeded() {
        if (settings.splitSeeded) return
        if (dao.getDays().isEmpty()) addTemplate(WorkoutMath.PPLUL)
        settings.splitSeeded = true
    }

    private suspend fun addTemplate(template: List<TemplateDay>) {
        val start = dao.getDays().size
        template.forEachIndexed { i, d ->
            dao.insertDayWithExercises(
                WorkoutDayEntity(name = d.name, sortOrder = start + i, weekdays = WorkoutMath.weekdaysCsv(d.weekdays.toSet())),
                d.exercises.map { e ->
                    WorkoutExerciseEntity(dayId = 0, name = e.name, targetSets = e.sets, targetReps = e.reps, restSeconds = e.restSeconds, sortOrder = 0)
                }
            )
        }
    }

    /** Starts a workout for [dayId] (or a free workout when null) and passes its id on. */
    fun startWorkout(dayId: Long?, onStarted: (Long) -> Unit) = viewModelScope.launch {
        val name = dayId?.let { dao.getDay(it)?.name } ?: "Free workout"
        val id = dao.insertSession(
            WorkoutSessionEntity(dayId = dayId, dayName = name, dateIso = today.toString(), startedAtEpochMs = System.currentTimeMillis())
        )
        onStarted(id)
    }

    fun deleteSession(id: Long) = viewModelScope.launch { dao.deleteSession(id) }

    // ---------------------------------------------------------------- split editing

    fun renameDay(day: WorkoutDayEntity, name: String) = viewModelScope.launch {
        if (name.isNotBlank()) dao.updateDay(day.copy(name = name.trim().take(30)))
    }

    /** A weekday belongs to one day of the split at a time, so moving it removes it from the other day. */
    fun toggleWeekday(day: WorkoutDayEntity, weekday: Int) = viewModelScope.launch {
        db.withTransaction {
            val current = WorkoutMath.weekdaysOf(day.weekdays)
            if (weekday in current) {
                dao.updateDay(day.copy(weekdays = WorkoutMath.weekdaysCsv(current - weekday)))
            } else {
                dao.getDays().filter { it.id != day.id && weekday in WorkoutMath.weekdaysOf(it.weekdays) }.forEach { other ->
                    dao.updateDay(other.copy(weekdays = WorkoutMath.weekdaysCsv(WorkoutMath.weekdaysOf(other.weekdays) - weekday)))
                }
                dao.updateDay(day.copy(weekdays = WorkoutMath.weekdaysCsv(current + weekday)))
            }
        }
    }

    fun addDay(name: String) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        dao.insertDay(WorkoutDayEntity(name = name.trim().take(30), sortOrder = dao.getDays().size, weekdays = ""))
    }

    fun deleteDay(id: Long) = viewModelScope.launch { dao.deleteDay(id) }

    fun saveExercise(exercise: WorkoutExerciseEntity) = viewModelScope.launch {
        if (exercise.name.isBlank()) return@launch
        val clean = exercise.copy(
            name = exercise.name.trim().take(50),
            targetSets = exercise.targetSets.coerceIn(1, 12),
            targetReps = exercise.targetReps.trim().ifBlank { "8–12" }.take(12),
            restSeconds = exercise.restSeconds.coerceIn(15, 600)
        )
        if (clean.id == 0L) dao.insertExercise(clean.copy(sortOrder = dao.getExercises(clean.dayId).size))
        else dao.updateExercise(clean)
    }

    fun deleteExercise(id: Long) = viewModelScope.launch { dao.deleteExercise(id) }

    /** Adds the PPLUL days again (after the user deleted them), keeping anything else. */
    fun restorePpl() = viewModelScope.launch { addTemplate(WorkoutMath.PPLUL) }

    fun setReminder(on: Boolean, minutes: Int) {
        settings.workoutReminderOn = on
        settings.workoutReminderMinutes = minutes
        scheduler.scheduleWorkoutReminder()
    }
}

/** One exercise on the workout screen: the plan (if any), the sets done today and last time's sets. */
data class SessionExercise(
    val name: String,
    val plan: WorkoutExerciseEntity?,
    val sets: List<WorkoutSetEntity>,
    val lastTime: List<WorkoutSetEntity>,
    val recordSetIds: Set<Long>
)

@HiltViewModel
class WorkoutSessionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    db: HabitzDatabase,
    private val restTimer: RestTimer,
    private val coach: CoachRepository
) : ViewModel() {
    private val dao = db.workoutDao()
    val sessionId: Long = savedStateHandle.get<Long>("sessionId") ?: 0L

    private val extraExercises = MutableStateFlow<List<String>>(emptyList())
    private val planned = MutableStateFlow<List<WorkoutExerciseEntity>>(emptyList())
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events

    val session: StateFlow<WorkoutSessionEntity?> =
        dao.observeSession(sessionId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val rest: StateFlow<RestTimerState?> = restTimer.state

    init {
        viewModelScope.launch {
            val s = dao.getSession(sessionId) ?: return@launch
            planned.value = s.dayId?.let { dao.getExercises(it) }.orEmpty()
        }
    }

    val exercises: StateFlow<List<SessionExercise>> = combine(
        dao.observeAllSets(), dao.observeSessions(), planned, extraExercises
    ) { allSets, sessions, plan, extra ->
        val startedAt = sessions.firstOrNull { it.id == sessionId }?.startedAtEpochMs ?: Long.MAX_VALUE
        val earlierSessions = sessions.filter { it.id != sessionId && it.startedAtEpochMs < startedAt }.sortedByDescending { it.startedAtEpochMs }
        val mine = allSets.filter { it.sessionId == sessionId }
        val names = (plan.map { it.name } + mine.map { it.exerciseName } + extra)
            .distinctBy { it.trim().lowercase() }
        names.map { name ->
            val key = name.trim().lowercase()
            val own = mine.filter { it.exerciseName.trim().lowercase() == key }
            val history = allSets.filter { it.sessionId != sessionId && it.exerciseName.trim().lowercase() == key }
            val lastSessionId = earlierSessions.firstOrNull { s -> history.any { it.sessionId == s.id } }?.id
            // A set is a record when it beats every set done before it (in earlier workouts or earlier today).
            val records = own.filter { set ->
                WorkoutMath.isPersonalRecord(set, history + own.filter { it.createdAtEpochMs < set.createdAtEpochMs })
            }.map { it.id }.toSet()
            SessionExercise(
                name = name,
                plan = plan.firstOrNull { it.name.trim().lowercase() == key },
                sets = own,
                lastTime = history.filter { it.sessionId == lastSessionId },
                recordSetIds = records
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** [weight] as written: "7.5" is kg, "7th tile" a machine step. */
    fun logSet(exercise: SessionExercise, weight: String, reps: Int) = viewModelScope.launch {
        if (reps <= 0) return@launch
        val (kg, text) = WorkoutMath.storedWeight(weight)
        val earlier = dao.getAllSets().filter { it.exerciseName.trim().equals(exercise.name.trim(), ignoreCase = true) }
        val set = WorkoutSetEntity(
            sessionId = sessionId,
            exerciseName = exercise.name,
            setNumber = (exercise.sets.maxOfOrNull { it.setNumber } ?: 0) + 1,
            weightKg = kg,
            reps = reps,
            createdAtEpochMs = System.currentTimeMillis(),
            weightText = text
        )
        dao.insertSet(set)
        if (WorkoutMath.isPersonalRecord(set, earlier)) {
            _events.tryEmit("New personal best: ${exercise.name} ${WorkoutMath.setText(set)}")
        }
        restTimer.start(exercise.plan?.restSeconds ?: 90, exercise.name)
    }

    fun deleteSet(id: Long) = viewModelScope.launch { dao.deleteSet(id) }

    fun addExercise(name: String) {
        if (name.isNotBlank()) extraExercises.value = extraExercises.value + name.trim().take(50)
    }

    fun addRest(seconds: Int) = restTimer.add(seconds)
    fun skipRest() = restTimer.stop()
    fun restFinishedOnScreen() = restTimer.finished()

    fun finish(onDone: () -> Unit) = viewModelScope.launch {
        val s = dao.getSession(sessionId) ?: return@launch
        restTimer.stop()
        dao.updateSession(s.copy(finishedAtEpochMs = System.currentTimeMillis()))
        runCatching { LocalDate.parse(s.dateIso) }.getOrNull()?.let { coach.workoutFinished(it) }
        onDone()
    }

    fun discard(onDone: () -> Unit) = viewModelScope.launch {
        restTimer.stop()
        dao.deleteSession(sessionId)
        onDone()
    }
}
