package com.habitztrackz.app.feature.assistant

import com.habitztrackz.app.core.date.HabitDayClock
import com.habitztrackz.app.data.remote.AssistantActionDto
import com.habitztrackz.app.data.remote.AssistantReminderDto
import com.habitztrackz.app.domain.model.Habit

/** Where an on-device conversation stands between two messages. */
sealed class QuickState {
    data object None : QuickState()
    data object AwaitingName : QuickState()
    data class AwaitingTime(val name: String, val alarm: Boolean) : QuickState()
    data class AwaitingAmPm(val name: String, val hour: Int, val minute: Int, val alarm: Boolean) : QuickState()
}

data class QuickAnswer(val reply: String, val action: AssistantActionDto?, val next: QuickState)

/**
 * Handles the most common voice commands on the phone itself, instantly and offline:
 * "create a new habit", "drink water at 8 am", "remind me to read at 9 pm", "no reminder", "I finished reading".
 *
 * Anything it is not sure about returns null and goes to the AI assistant on the server, which sees the whole
 * conversation, so nothing is lost by trying here first.
 */
object QuickCommands {

    fun handle(message: String, habits: List<Habit>, state: QuickState, use24Hour: Boolean): QuickAnswer? {
        val text = normalize(message)
        if (text.isBlank()) return null
        return when (state) {
            is QuickState.AwaitingAmPm -> amPm(text, state, use24Hour)
            is QuickState.AwaitingTime -> time(text, state, use24Hour)
            QuickState.AwaitingName -> if (needsServer(text)) null else named(text, alarmWanted(text), use24Hour)
            QuickState.None -> fresh(text, habits, use24Hour)
        }
    }

    // ---- Intents ----

    private fun fresh(text: String, habits: List<Habit>, use24Hour: Boolean): QuickAnswer? {
        CREATE.matchEntire(text)?.let { m ->
            if (needsServer(text)) return null
            val rest = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }.orEmpty().trim()
            if (rest.isEmpty()) {
                return QuickAnswer(
                    "Sure! What habit do you want to build? You can say a name and a time, like \"Drink water at 8 AM\".",
                    null,
                    QuickState.AwaitingName
                )
            }
            return named(rest, alarmWanted(text), use24Hour)
        }
        return complete(text, habits)
    }

    private fun named(raw: String, alarm: Boolean, use24Hour: Boolean): QuickAnswer? {
        val found = findTime(raw)
        val name = cleanName(found?.let { raw.removeRange(it.range) } ?: raw) ?: return null
        return when (val t = found?.time) {
            null -> QuickAnswer(
                "What time should I remind you about $name? Say a time, or \"no reminder\".",
                null,
                QuickState.AwaitingTime(name, alarm)
            )
            is Time.Exact -> created(name, t.hour, t.minute, alarm, use24Hour)
            is Time.Ambiguous -> askAmPm(name, t.hour, t.minute, alarm)
        }
    }

    private fun time(text: String, state: QuickState.AwaitingTime, use24Hour: Boolean): QuickAnswer? {
        val alarm = state.alarm || alarmWanted(text)
        return when (val t = findTime(text)?.time) {
            is Time.Exact -> created(state.name, t.hour, t.minute, alarm, use24Hour)
            is Time.Ambiguous -> askAmPm(state.name, t.hour, t.minute, alarm)
            null -> if (NO_REMINDER.containsMatchIn(text)) created(state.name, null, null, state.alarm, use24Hour) else null
        }
    }

    private fun amPm(text: String, state: QuickState.AwaitingAmPm, use24Hour: Boolean): QuickAnswer? {
        val h = state.hour % 12
        val hour = when {
            AM.containsMatchIn(text) -> h
            PM.containsMatchIn(text) -> h + 12
            else -> return null
        }
        return created(state.name, hour, state.minute, state.alarm, use24Hour)
    }

    private fun complete(text: String, habits: List<Habit>): QuickAnswer? {
        if (!DONE.containsMatchIn(text) || NEGATION.containsMatchIn(text)) return null
        val matches = habits.filter { h ->
            val name = normalize(h.name)
            name.isNotBlank() && Regex("\\b${Regex.escape(name)}\\b").containsMatchIn(text)
        }
        val habit = matches.singleOrNull() ?: return null
        return QuickAnswer(
            "Nice work! ${habit.name} is done for today.",
            AssistantActionDto(type = "complete_habit", habitId = habit.id),
            QuickState.None
        )
    }

    // ---- Replies ----

    private fun created(name: String, hour: Int?, minute: Int?, alarm: Boolean, use24Hour: Boolean): QuickAnswer {
        val reminders = if (hour != null && minute != null) listOf(AssistantReminderDto(hour, minute, alarm)) else emptyList()
        val reply = if (reminders.isEmpty()) {
            "Done! I created $name. You can add a reminder any time."
        } else {
            val at = HabitDayClock.formatTime(hour!!, minute!!, use24Hour)
            val what = if (alarm) "ring an alarm" else "remind you"
            "Done! $name will $what every day at $at. You can change its colour, icon and more in the habit."
        }
        return QuickAnswer(reply, AssistantActionDto(type = "create_habit", name = name, reminders = reminders), QuickState.None)
    }

    private fun askAmPm(name: String, hour: Int, minute: Int, alarm: Boolean): QuickAnswer {
        val clock = if (minute == 0) "$hour" else "$hour:${minute.toString().padStart(2, '0')}"
        return QuickAnswer("$clock AM or $clock PM?", null, QuickState.AwaitingAmPm(name, hour, minute, alarm))
    }

    // ---- Parsing ----

    sealed class Time {
        data class Exact(val hour: Int, val minute: Int) : Time()
        data class Ambiguous(val hour: Int, val minute: Int) : Time()
    }

    data class FoundTime(val time: Time, val range: IntRange)

    /** Finds a reminder time such as "at 8 am", "8:30pm", "at 21:15", "at 7 in the evening", "at night", "noon". */
    fun findTime(text: String): FoundTime? {
        CLOCK.find(text)?.let { m ->
            val hour = m.groupValues[2].toInt()
            val minute = m.groupValues[3].ifEmpty { "0" }.toInt()
            if (hour > 23 || minute > 59) return null
            val suffix = m.groupValues[4]
            val time = when {
                suffix.isNotEmpty() && hour in 1..12 -> {
                    val pm = PM.containsMatchIn(suffix)
                    Time.Exact(if (pm) hour % 12 + 12 else hour % 12, minute)
                }
                suffix.isNotEmpty() -> return null // "15 pm" is not a time
                hour == 0 || hour > 12 || m.groupValues[2].startsWith("0") -> Time.Exact(hour, minute)
                else -> Time.Ambiguous(hour, minute)
            }
            // A bare number with no "at" and no am/pm ("read 2 books") is not a time.
            if (m.groupValues[1].isEmpty() && suffix.isEmpty() && m.groupValues[3].isEmpty()) return null
            return FoundTime(time, m.range)
        }
        PART_OF_DAY.find(text)?.let { m ->
            val (h, mm) = when (m.groupValues[2]) {
                "noon", "midday" -> 12 to 0
                "midnight" -> 0 to 0
                "morning" -> 8 to 0
                "afternoon" -> 14 to 0
                "evening" -> 19 to 0
                else -> 21 to 0 // night, tonight
            }
            return FoundTime(Time.Exact(h, mm), m.range)
        }
        return null
    }

    private fun cleanName(raw: String): String? {
        var s = " $raw "
        repeat(3) { FILLERS.forEach { s = s.replace(it, " ") } }
        s = s.replace(Regex("\\s+"), " ").trim()
        if (s.isEmpty() || s.split(' ').size > 6 || s.any { it.isDigit() }) return null
        return s.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
    }

    /** Things that need the AI: amounts, weekdays, quitting, limits. */
    private fun needsServer(text: String) = SERVER_ONLY.containsMatchIn(text) ||
        Regex("\\d+\\s*(glass|cup|litre|liter|ml|page|book|step|km|mile|minute|min|hour|hr|time|rep|set|chapter)").containsMatchIn(text)

    private fun alarmWanted(text: String) = Regex("\\balarm\\b|\\bloud\\b|\\bwake me\\b").containsMatchIn(text)

    internal fun normalize(input: String): String = input.lowercase()
        .replace(Regex("\\b([ap])\\.\\s?m\\.?"), "$1m")
        .replace("o'clock", "")
        .replace(Regex("[^a-z0-9:\\s']"), " ")
        .replace("'", "")
        .replace(Regex("\\s+"), " ")
        .trim()

    private val CREATE = Regex(
        "^(?:please |hey |ok |okay )?(?:can you |could you |i want to |i wanna |id like to |help me )?" +
            "(?:create|add|make|start|set up|setup|build|track|begin)(?: me)?(?: a| an)?(?: new)? habit(?: called| named| for| to)?(.*)$" +
            "|^(?:new habit|a new habit)(?: called| named)?(.*)$" +
            "|^remind me (?:to |about )(.*)$"
    )
    private val CLOCK = Regex("(\\b(?:at|by|@)\\s*)?\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a m|p m|in the morning|in the evening|in the afternoon|at night|tonight)?\\b")
    private val PART_OF_DAY = Regex("(\\b(?:in the|at|every|each|this)\\s+)?\\b(morning|afternoon|evening|night|tonight|noon|midday|midnight)\\b")
    private val AM = Regex("\\b(am|a m|morning)\\b")
    private val PM = Regex("\\b(pm|p m|evening|afternoon|night|tonight)\\b")
    private val NO_REMINDER = Regex("^(no|nope|none|skip|no thanks|no thank you|not now|without (a )?reminder|no reminders?|dont remind me)\\b")
    private val DONE = Regex("\\b(done|did|finished|finish|completed|complete|mark|tick|check off|checked off)\\b")
    private val NEGATION = Regex("\\b(not|didnt|didn t|havent|haven t|dont|never|undo|unmark)\\b")
    private val SERVER_ONLY = Regex(
        "\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday|weekdays?|weekends?|weekly|twice|quit|stop|avoid|limit|less than|no more than|at most)\\b"
    )
    private val FILLERS = listOf(
        Regex(" (?:every ?day|daily|each day|everyday|every morning|every evening|every night) "),
        Regex(" (?:with|as) (?:an |a )?(?:loud )?alarm "),
        Regex(" (?:alarm|habit|reminder|please) "),
        Regex("^ (?:to|a|an|the|my|for|called|named|i want to|i will) "),
        Regex(" (?:at|by|on) $")
    )
}
