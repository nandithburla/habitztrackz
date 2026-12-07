package com.habitztrackz.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.habitztrackz.app.data.local.db.HabitzDatabase
import com.habitztrackz.app.data.local.entity.HabitEntity
import com.habitztrackz.app.data.local.entity.HabitRecordEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HabitzDatabaseInstrumentedTest {

    private lateinit var db: HabitzDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            HabitzDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertHabitAndRecordPersistsInRoom() = runBlocking {
        val habitId = db.habitDao().insertHabit(
            HabitEntity(
                name = "Morning Walk",
                startDateIso = "2026-06-01"
            )
        )
        db.habitRecordDao().upsertRecord(
            HabitRecordEntity(
                habitId = habitId,
                dateIso = "2026-06-01",
                status = "COMPLETED",
                progressValue = 1.0,
                targetValueSnapshot = 1.0
            )
        )
        val fetched = db.habitRecordDao().getRecord(habitId, "2026-06-01")
        assertEquals("COMPLETED", fetched?.status)
    }
}
