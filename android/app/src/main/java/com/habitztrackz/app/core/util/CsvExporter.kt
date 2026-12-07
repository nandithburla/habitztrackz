package com.habitztrackz.app.core.util

import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.domain.model.HabitRecord

/**
 * Generates clean RFC-4180 compliant CSV reports for V1.0 analytics export.
 * (PDF report generation is reserved for V1.1.)
 */
object CsvExporter {

    fun buildHabitHistoryCsv(
        habits: List<Habit>,
        records: List<HabitRecord>
    ): String {
        val habitMap = habits.associateBy { it.id }
        val sb = StringBuilder()
        sb.appendLine("Date,Habit,Category,Group,Type,Status,Progress,Target,Unit,Note")
        records.sortedWith(compareByDescending<HabitRecord> { it.date }.thenBy { it.habitId })
            .forEach { rec ->
                val habit = habitMap[rec.habitId]
                val row = listOf(
                    rec.date.toString(),
                    habit?.name ?: "Habit #${rec.habitId}",
                    habit?.category ?: "",
                    habit?.groupName ?: "",
                    rec.habitTypeSnapshot.name,
                    rec.status.name,
                    rec.progressValue.toString(),
                    rec.targetValueSnapshot.toString(),
                    habit?.unit ?: "",
                    rec.note
                ).joinToString(",") { escapeCsv(it) }
                sb.appendLine(row)
            }
        return sb.toString()
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
    }
}
