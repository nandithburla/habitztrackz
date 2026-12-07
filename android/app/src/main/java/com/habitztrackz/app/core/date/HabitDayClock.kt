package com.habitztrackz.app.core.date

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Resolves the logical "habit date" taking the user's custom habit-day boundary
 * (e.g., 04:00 AM) and the device's current local time zone into account.
 */
object HabitDayClock {

    fun currentHabitDate(
        dayStartHour: Int = 0,
        dayStartMinute: Int = 0,
        now: LocalDateTime = LocalDateTime.now(ZoneId.systemDefault())
    ): LocalDate {
        val boundary = LocalTime.of(
            dayStartHour.coerceIn(0, 23),
            dayStartMinute.coerceIn(0, 59)
        )
        return if (now.toLocalTime().isBefore(boundary)) {
            now.toLocalDate().minusDays(1)
        } else {
            now.toLocalDate()
        }
    }

    fun startOfWeek(date: LocalDate, firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY): LocalDate {
        return date.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
    }

    fun endOfWeek(date: LocalDate, firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY): LocalDate {
        return startOfWeek(date, firstDayOfWeek).plusDays(6)
    }

    fun formatDate(date: LocalDate, pattern: String = "EEE, MMM d"): String {
        return date.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    }

    fun formatTime(hour: Int, minute: Int, use24Hour: Boolean): String {
        val time = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        val pattern = if (use24Hour) "HH:mm" else "h:mm a"
        return time.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    }

    fun formatDurationSeconds(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return when {
            hours > 0 -> String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, seconds)
            minutes > 0 -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
            else -> String.format(Locale.US, "%ds", seconds)
        }
    }
}
