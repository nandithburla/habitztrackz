package com.habitztrackz.app.domain.engine

import com.habitztrackz.app.domain.model.Achievement
import com.habitztrackz.app.domain.model.AchievementCategory

data class AchievementSnapshot(
    val totalCompletions: Int,
    val bestStreak: Int,
    val perfectDaysCount: Int,
    val activeHabitsCount: Int,
    val journalEntriesCount: Int,
    val completedChallengesCount: Int,
    val joinedSocialChallenge: Boolean,
    val createdBackup: Boolean
)

/**
 * Built-in V1.0 achievement catalog and unlock evaluation engine.
 */
object AchievementEngine {

    fun builtInCatalog(): List<Achievement> = listOf(
        // Consistency
        Achievement(0, "cons_first_perfect", AchievementCategory.CONSISTENCY, "Clean Sweep", "Complete 100% of scheduled habits in a single day.", 1),
        Achievement(0, "cons_perfect_7", AchievementCategory.CONSISTENCY, "Steady Rhythm", "Achieve 7 perfect days.", 7),
        Achievement(0, "cons_perfect_30", AchievementCategory.CONSISTENCY, "Unshakable Routine", "Achieve 30 perfect days.", 30),

        // Completion Milestones
        Achievement(0, "comp_1", AchievementCategory.COMPLETION_MILESTONES, "First Step", "Record your very first habit completion.", 1),
        Achievement(0, "comp_25", AchievementCategory.COMPLETION_MILESTONES, "Momentum Builder", "Reach 25 total habit completions.", 25),
        Achievement(0, "comp_100", AchievementCategory.COMPLETION_MILESTONES, "Century Club", "Reach 100 total habit completions.", 100),
        Achievement(0, "comp_500", AchievementCategory.COMPLETION_MILESTONES, "Master of Craft", "Reach 500 total habit completions.", 500),

        // Streak Milestones
        Achievement(0, "streak_3", AchievementCategory.STREAK_MILESTONES, "Spark Ignited", "Reach a 3-occurrence streak on any habit.", 3),
        Achievement(0, "streak_7", AchievementCategory.STREAK_MILESTONES, "Seven Straight", "Reach a 7-occurrence streak on any habit.", 7),
        Achievement(0, "streak_21", AchievementCategory.STREAK_MILESTONES, "Habit Formed", "Reach a 21-occurrence streak on any habit.", 21),
        Achievement(0, "streak_66", AchievementCategory.STREAK_MILESTONES, "Automaticity", "Reach a 66-occurrence streak on any habit.", 66),

        // Personal Records
        Achievement(0, "rec_5_habits", AchievementCategory.PERSONAL_RECORDS, "Balanced Architect", "Maintain 5 active habits simultaneously.", 5),
        Achievement(0, "rec_journal_7", AchievementCategory.PERSONAL_RECORDS, "Mindful Chronicler", "Write 7 daily journal reflections.", 7),
        Achievement(0, "rec_streak_100", AchievementCategory.PERSONAL_RECORDS, "Centurion Streak", "Reach a personal best streak of 100 occurrences.", 100),

        // Challenge Milestones
        Achievement(0, "chal_first", AchievementCategory.CHALLENGE_MILESTONES, "Challenger", "Complete your first personal challenge.", 1),
        Achievement(0, "chal_three", AchievementCategory.CHALLENGE_MILESTONES, "Relentless Finisher", "Complete 3 challenges.", 3),
        Achievement(0, "chal_social", AchievementCategory.CHALLENGE_MILESTONES, "Friendly Rival", "Join or create a social challenge.", 1),

        // Special
        Achievement(0, "spec_backup", AchievementCategory.SPECIAL, "Vault Keeper", "Create your first local or encrypted backup.", 1)
    )

    /**
     * Evaluates all achievements against [snapshot].
     * Returns pair of (updated full list, newly unlocked achievements).
     */
    fun evaluate(
        existing: List<Achievement>,
        snapshot: AchievementSnapshot,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Pair<List<Achievement>, List<Achievement>> {
        val newlyUnlocked = mutableListOf<Achievement>()
        val updated = existing.map { achievement ->
            val progress = when (achievement.code) {
                "cons_first_perfect", "cons_perfect_7", "cons_perfect_30" -> snapshot.perfectDaysCount
                "comp_1", "comp_25", "comp_100", "comp_500" -> snapshot.totalCompletions
                "streak_3", "streak_7", "streak_21", "streak_66", "rec_streak_100" -> snapshot.bestStreak
                "rec_5_habits" -> snapshot.activeHabitsCount
                "rec_journal_7" -> snapshot.journalEntriesCount
                "chal_first", "chal_three" -> snapshot.completedChallengesCount
                "chal_social" -> if (snapshot.joinedSocialChallenge) 1 else 0
                "spec_backup" -> if (snapshot.createdBackup) 1 else 0
                else -> achievement.currentProgress
            }

            val shouldUnlock = !achievement.isUnlocked && progress >= achievement.targetValue
            val next = achievement.copy(
                currentProgress = progress.coerceAtMost(achievement.targetValue),
                isUnlocked = achievement.isUnlocked || shouldUnlock,
                unlockedAtEpochMs = if (shouldUnlock) nowEpochMs else achievement.unlockedAtEpochMs
            )
            if (shouldUnlock) newlyUnlocked.add(next)
            next
        }
        return updated to newlyUnlocked
    }
}
