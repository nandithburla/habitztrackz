package com.habitztrackz.app.feature.workout

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitztrackz.app.core.apps.RestTimer
import com.habitztrackz.app.core.apps.RestTimerState
import com.habitztrackz.app.core.apps.ToolReminderScheduler
import com.habitztrackz.app.core.apps.ToolSettings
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

data class WorkoutReminder(val on: Boolean, val minutes: Int)

@HiltViewModel
class WorkoutViewModel @Inject constructor(
    private val db: HabitzDatabase,
    private val settings: ToolSettings,
    private val scheduler: ToolReminderScheduler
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
            SessionSummary(s, own.size, WorkoutMath.volume(own), own.map { it.exerciseName.lowercase() }.distinct().size)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personalBests: StateFlow<List<PersonalBest>> = dao.observeAllSets()
        .map { WorkoutMath.personalBests(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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
    private val restTimer: RestTimer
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

    fun logSet(exercise: SessionExercise, weightKg: Double, reps: Int) = viewModelScope.launch {
        if (reps <= 0 || weightKg < 0) return@launch
        val earlier = dao.getAllSets().filter { it.exerciseName.trim().equals(exercise.name.trim(), ignoreCase = true) }
        val set = WorkoutSetEntity(
            sessionId = sessionId,
            exerciseName = exercise.name,
            setNumber = exercise.sets.size + 1,
            weightKg = weightKg,
            reps = reps,
            createdAtEpochMs = System.currentTimeMillis()
        )
        dao.insertSet(set)
        if (WorkoutMath.isPersonalRecord(set, earlier)) {
            _events.tryEmit("New personal best: ${exercise.name} ${WorkoutMath.setText(weightKg, reps)}")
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
        onDone()
    }

    fun discard(onDone: () -> Unit) = viewModelScope.launch {
        restTimer.stop()
        dao.deleteSession(sessionId)
        onDone()
    }
}
