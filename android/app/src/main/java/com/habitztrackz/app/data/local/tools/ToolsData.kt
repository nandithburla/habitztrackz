package com.habitztrackz.app.data.local.tools

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

// ---------------------------------------------------------------- Surplus calculator

/** The single saved calorie plan (id is always 1). */
@Serializable
@Entity(tableName = "surplus_profile")
data class SurplusProfileEntity(
    @PrimaryKey val id: Int = 1,
    val sex: String = "MALE",
    val age: Int = 22,
    val heightCm: Double = 175.0,
    val weightKg: Double = 65.0,
    val activity: String = "MODERATE",
    val goal: String = "LEAN_BULK",
    val customSurplus: Int = 300,
    val proteinPerKg: Double = 2.0,
    val updatedAtEpochMs: Long = 0L
)

/** One weigh-in per day. */
@Serializable
@Entity(tableName = "body_weights")
data class BodyWeightEntity(
    @PrimaryKey val dateIso: String,
    val weightKg: Double,
    val updatedAtEpochMs: Long = 0L
)

/** Something eaten: just calories and protein, optionally named. */
@Serializable
@Entity(tableName = "food_logs", indices = [Index("dateIso")])
data class FoodLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val name: String,
    val calories: Int,
    val proteinG: Int,
    val createdAtEpochMs: Long
)

@Dao
interface SurplusDao {
    @Query("SELECT * FROM surplus_profile WHERE id = 1")
    fun observeProfile(): Flow<SurplusProfileEntity?>

    @Query("SELECT * FROM surplus_profile WHERE id = 1")
    suspend fun getProfile(): SurplusProfileEntity?

    @Upsert
    suspend fun upsertProfile(profile: SurplusProfileEntity)

    @Query("SELECT * FROM body_weights ORDER BY dateIso ASC")
    fun observeWeights(): Flow<List<BodyWeightEntity>>

    @Query("SELECT * FROM body_weights ORDER BY dateIso ASC")
    suspend fun getAllWeights(): List<BodyWeightEntity>

    @Upsert
    suspend fun upsertWeight(weight: BodyWeightEntity)

    @Query("DELETE FROM body_weights WHERE dateIso = :dateIso")
    suspend fun deleteWeight(dateIso: String)

    @Query("SELECT * FROM food_logs WHERE dateIso = :dateIso ORDER BY createdAtEpochMs ASC")
    fun observeFood(dateIso: String): Flow<List<FoodLogEntity>>

    @Query("SELECT * FROM food_logs ORDER BY createdAtEpochMs ASC")
    suspend fun getAllFood(): List<FoodLogEntity>

    @Insert
    suspend fun insertFood(food: FoodLogEntity): Long

    @Query("DELETE FROM food_logs WHERE id = :id")
    suspend fun deleteFood(id: Long)

    @Query("DELETE FROM surplus_profile")
    suspend fun deleteProfile()

    @Query("DELETE FROM body_weights")
    suspend fun deleteAllWeights()

    @Query("DELETE FROM food_logs")
    suspend fun deleteAllFood()
}

// ---------------------------------------------------------------- Workout tracker

/** A day of the split (e.g. "Push"). [weekdays] holds ISO day numbers, 1 = Monday, comma separated. */
@Serializable
@Entity(tableName = "workout_days")
data class WorkoutDayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int,
    val weekdays: String
)

@Serializable
@Entity(
    tableName = "workout_exercises",
    foreignKeys = [ForeignKey(entity = WorkoutDayEntity::class, parentColumns = ["id"], childColumns = ["dayId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("dayId")]
)
data class WorkoutExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dayId: Long,
    val name: String,
    val targetSets: Int,
    val targetReps: String,
    val restSeconds: Int,
    val sortOrder: Int
)

/** One workout. [finishedAtEpochMs] is null while it is still going. */
@Serializable
@Entity(tableName = "workout_sessions", indices = [Index("dateIso")])
data class WorkoutSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dayId: Long?,
    val dayName: String,
    val dateIso: String,
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long? = null
)

@Serializable
@Entity(
    tableName = "workout_sets",
    foreignKeys = [ForeignKey(entity = WorkoutSessionEntity::class, parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sessionId"), Index("exerciseName")]
)
data class WorkoutSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseName: String,
    val setNumber: Int,
    val weightKg: Double,
    val reps: Int,
    val createdAtEpochMs: Long
)

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM workout_days ORDER BY sortOrder ASC, id ASC")
    fun observeDays(): Flow<List<WorkoutDayEntity>>

    @Query("SELECT * FROM workout_days ORDER BY sortOrder ASC, id ASC")
    suspend fun getDays(): List<WorkoutDayEntity>

    @Query("SELECT * FROM workout_days WHERE id = :id")
    suspend fun getDay(id: Long): WorkoutDayEntity?

    @Insert
    suspend fun insertDay(day: WorkoutDayEntity): Long

    @Update
    suspend fun updateDay(day: WorkoutDayEntity)

    @Query("DELETE FROM workout_days WHERE id = :id")
    suspend fun deleteDay(id: Long)

    @Query("SELECT * FROM workout_exercises ORDER BY dayId ASC, sortOrder ASC, id ASC")
    fun observeExercises(): Flow<List<WorkoutExerciseEntity>>

    @Query("SELECT * FROM workout_exercises ORDER BY dayId ASC, sortOrder ASC, id ASC")
    suspend fun getAllExercises(): List<WorkoutExerciseEntity>

    @Query("SELECT * FROM workout_exercises WHERE dayId = :dayId ORDER BY sortOrder ASC, id ASC")
    suspend fun getExercises(dayId: Long): List<WorkoutExerciseEntity>

    @Insert
    suspend fun insertExercise(exercise: WorkoutExerciseEntity): Long

    @Update
    suspend fun updateExercise(exercise: WorkoutExerciseEntity)

    @Query("DELETE FROM workout_exercises WHERE id = :id")
    suspend fun deleteExercise(id: Long)

    @Query("SELECT * FROM workout_sessions ORDER BY startedAtEpochMs DESC")
    fun observeSessions(): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_sessions ORDER BY startedAtEpochMs ASC")
    suspend fun getAllSessions(): List<WorkoutSessionEntity>

    @Query("SELECT * FROM workout_sessions WHERE id = :id")
    fun observeSession(id: Long): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_sessions WHERE id = :id")
    suspend fun getSession(id: Long): WorkoutSessionEntity?

    @Insert
    suspend fun insertSession(session: WorkoutSessionEntity): Long

    @Update
    suspend fun updateSession(session: WorkoutSessionEntity)

    @Query("DELETE FROM workout_sessions WHERE id = :id")
    suspend fun deleteSession(id: Long)

    @Query("SELECT * FROM workout_sets ORDER BY createdAtEpochMs ASC")
    fun observeAllSets(): Flow<List<WorkoutSetEntity>>

    @Query("SELECT * FROM workout_sets ORDER BY createdAtEpochMs ASC")
    suspend fun getAllSets(): List<WorkoutSetEntity>

    @Query("SELECT * FROM workout_sets WHERE sessionId = :sessionId ORDER BY createdAtEpochMs ASC")
    fun observeSets(sessionId: Long): Flow<List<WorkoutSetEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSet(set: WorkoutSetEntity): Long

    @Query("DELETE FROM workout_sets WHERE id = :id")
    suspend fun deleteSet(id: Long)

    @Query("DELETE FROM workout_days")
    suspend fun deleteAllDays()

    @Query("DELETE FROM workout_sessions")
    suspend fun deleteAllSessions()

    @Transaction
    suspend fun insertDayWithExercises(day: WorkoutDayEntity, exercises: List<WorkoutExerciseEntity>): Long {
        val dayId = insertDay(day)
        exercises.forEachIndexed { i, e -> insertExercise(e.copy(id = 0, dayId = dayId, sortOrder = i)) }
        return dayId
    }
}
