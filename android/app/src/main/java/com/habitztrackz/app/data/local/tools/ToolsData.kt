package com.habitztrackz.app.data.local.tools

import androidx.room.ColumnInfo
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

// ---------------------------------------------------------------- Nutrition (called "Surplus calculator" before v1.5)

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

/** Something eaten. [meal] is a MealType name, or empty when no meal was chosen. */
@Serializable
@Entity(tableName = "food_logs", indices = [Index("dateIso")])
data class FoodLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val name: String,
    val calories: Int,
    val proteinG: Int,
    val createdAtEpochMs: Long,
    @ColumnInfo(defaultValue = "") val meal: String = "",
    @ColumnInfo(defaultValue = "") val amount: String = "",
    @ColumnInfo(defaultValue = "0") val carbsG: Int = 0,
    @ColumnInfo(defaultValue = "0") val fatG: Int = 0,
    @ColumnInfo(defaultValue = "0") val estimated: Boolean = false
)

/** A food the user asked the assistant to remember, with its usual amount. */
@Serializable
@Entity(tableName = "saved_foods")
data class SavedFoodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amount: String,
    val calories: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int
)

/** The user's own imported plan (targets, shake, split, habits) as JSON; see CoachPlan. The id is always 1. */
@Serializable
@Entity(tableName = "coach_plan")
data class CoachPlanEntity(@PrimaryKey val id: Int = 1, val json: String, val updatedAtEpochMs: Long = 0L)

@Dao
interface SurplusDao {
    @Query("SELECT * FROM coach_plan WHERE id = 1")
    fun observeCoachPlan(): Flow<CoachPlanEntity?>

    @Query("SELECT * FROM coach_plan WHERE id = 1")
    suspend fun getCoachPlan(): CoachPlanEntity?

    @Upsert
    suspend fun upsertCoachPlan(plan: CoachPlanEntity)

    @Query("DELETE FROM coach_plan")
    suspend fun deleteCoachPlan()

    @Query("SELECT * FROM saved_foods ORDER BY name ASC")
    fun observeSavedFoods(): Flow<List<SavedFoodEntity>>

    @Query("SELECT * FROM saved_foods ORDER BY name ASC")
    suspend fun getSavedFoods(): List<SavedFoodEntity>

    @Insert
    suspend fun insertSavedFood(food: SavedFoodEntity): Long

    @Query("DELETE FROM saved_foods WHERE id = :id")
    suspend fun deleteSavedFood(id: Long)

    @Query("DELETE FROM saved_foods WHERE name = :name COLLATE NOCASE")
    suspend fun deleteSavedFoodNamed(name: String)

    @Query("DELETE FROM saved_foods")
    suspend fun deleteAllSavedFoods()

    @Query("SELECT * FROM food_logs WHERE dateIso = :dateIso ORDER BY createdAtEpochMs ASC")
    suspend fun getFood(dateIso: String): List<FoodLogEntity>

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
    val sortOrder: Int,
    /** Muscles this exercise counts for in the weekly set targets, comma separated (e.g. "lats"). */
    @ColumnInfo(defaultValue = "") val muscles: String = "",
    /** Weight to start with, as written ("7th tile"), shown until a workout is logged. */
    @ColumnInfo(defaultValue = "") val startWeight: String = ""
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
    val finishedAtEpochMs: Long? = null,
    @ColumnInfo(defaultValue = "") val note: String = ""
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
    val createdAtEpochMs: Long,
    /** The weight as written when it is not plain kg ("7th tile", "5 kg plate per side"); empty for plain kg. */
    @ColumnInfo(defaultValue = "") val weightText: String = "",
    /** "R" or "L" when each side was logged separately; both rows share one [setNumber]. */
    @ColumnInfo(defaultValue = "") val side: String = "",
    /** The lighter part of a drop set; shares its [setNumber] with the first part. */
    @ColumnInfo(defaultValue = "0") val isDrop: Boolean = false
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
