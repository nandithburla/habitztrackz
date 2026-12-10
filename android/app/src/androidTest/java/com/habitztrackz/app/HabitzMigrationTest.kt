package com.habitztrackz.app

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.habitztrackz.app.data.local.db.HabitzDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies that upgrading the app (database v1 → latest) keeps every piece of personal data.
 * Runs on an emulator in CI (Android CI workflow) and on a physical device via connectedDebugAndroidTest.
 */
@RunWith(AndroidJUnit4::class)
class HabitzMigrationTest {

    private val testDb = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        HabitzDatabase::class.java
    )

    @Test
    fun migrate1ToLatest_preservesPersonalData() {
        helper.createDatabase(testDb, 1).apply {
            execSQL(
                "INSERT INTO local_profile (id, displayName, photoPath, anonymousSocialId, socialDisplayName, onboardingCompleted, createdAtEpochMs) " +
                    "VALUES (1, 'Alex', NULL, 'anon-1', 'Alex', 1, 1)"
            )
            execSQL(
                "INSERT INTO habits (id, name, description, type, category, groupName, iconName, colorHex, customImagePath, targetValue, unit, " +
                    "priority, startDateIso, isPaused, pausedFromDateIso, isArchived, skipBehavior, autoComplete, retainAboveTarget, createdAtEpochMs, updatedAtEpochMs) " +
                    "VALUES (7, 'Read 20 min', '', 'DURATION', 'Learning', '', 'book', 0, NULL, 20.0, 'min', 'HIGH', '2026-01-01', 0, NULL, 0, 'NEUTRAL', 1, 0, 1, 1)"
            )
            execSQL(
                "INSERT INTO habit_records (id, habitId, dateIso, status, progressValue, targetValueSnapshot, habitTypeSnapshot, note, completedAtEpochMs, updatedAtEpochMs) " +
                    "VALUES (1, 7, '2026-01-02', 'COMPLETED', 20.0, 20.0, 'DURATION', 'felt good', 2, 2)"
            )
            execSQL(
                "INSERT INTO journal_entries (id, dateIso, content, mood, tagsJson, photoPathsJson, habitNotesJson, createdAtEpochMs, updatedAtEpochMs) " +
                    "VALUES (1, '2026-01-02', 'Private reflection', 'GOOD', '[]', '[\"/data/x/journal_photos/img_1.jpg\"]', '{}', 3, 3)"
            )
            execSQL(
                "INSERT INTO social_challenges_cache (serverId, inviteCode, title, description, isCreator, creatorToken, linkedHabitId, status, startDateIso, endDateIso, " +
                    "myProgressPercent, participantsJson, pendingJoinRequestsJson, lastSyncedAtEpochMs) " +
                    "VALUES ('old', 'HTZ-1', 'Old', '', 1, 'plain', 7, 'ACTIVE', '2026-01-01', '2026-01-30', 0, '[]', '[]', 0)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(testDb, 2, true, *HabitzDatabase.ALL_MIGRATIONS)

        db.query("SELECT name, targetValue FROM habits WHERE id = 7").use { c ->
            c.moveToFirst(); assertEquals("Read 20 min", c.getString(0)); assertEquals(20.0, c.getDouble(1), 0.0)
        }
        db.query("SELECT COUNT(*) FROM habit_records WHERE habitId = 7 AND note = 'felt good'").use { c ->
            c.moveToFirst(); assertEquals(1, c.getInt(0))
        }
        db.query("SELECT content, photoPathsJson FROM journal_entries WHERE id = 1").use { c ->
            c.moveToFirst(); assertEquals("Private reflection", c.getString(0)); assertEquals("[\"/data/x/journal_photos/img_1.jpg\"]", c.getString(1))
        }
        db.query("SELECT displayName, onboardingCompleted FROM local_profile WHERE id = 1").use { c ->
            c.moveToFirst(); assertEquals("Alex", c.getString(0)); assertEquals(1, c.getInt(1))
        }
        // Only the disposable V1 social-server cache (no usable credential) is cleared.
        db.query("SELECT COUNT(*) FROM social_challenges_cache").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }
}
