package com.habitztrackz.app

import com.habitztrackz.app.data.remote.AssistantReminderDto
import com.habitztrackz.app.domain.model.Habit
import com.habitztrackz.app.feature.assistant.QuickAnswer
import com.habitztrackz.app.feature.assistant.QuickCommands
import com.habitztrackz.app.feature.assistant.QuickState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickCommandsTest {
    private val habits = listOf(Habit(id = 1, name = "Reading"), Habit(id = 2, name = "Drink Water"))

    private fun say(text: String, state: QuickState = QuickState.None): QuickAnswer? =
        QuickCommands.handle(text, habits, state, use24Hour = false)

    private fun assertCreates(answer: QuickAnswer?, name: String, vararg reminders: AssistantReminderDto) {
        assertNotNull(answer)
        val action = answer!!.action
        assertEquals("create_habit", action?.type)
        assertEquals(name, action?.name)
        assertEquals(reminders.toList(), action?.reminders)
        assertEquals(QuickState.None, answer.next)
    }

    @Test
    fun `create a new habit asks for the name, then the time`() {
        val first = say("Create a new habit")!!
        assertNull(first.action)
        assertEquals(QuickState.AwaitingName, first.next)

        val second = say("meditation", first.next)!!
        assertNull(second.action)
        assertEquals(QuickState.AwaitingTime("Meditation", false), second.next)

        assertCreates(say("at 7 a.m.", second.next), "Meditation", AssistantReminderDto(7, 0, false))
    }

    @Test
    fun `name and time in one sentence create the habit at once`() {
        assertCreates(say("Add a habit drink juice every day at 8:30 pm"), "Drink Juice", AssistantReminderDto(20, 30, false))
        assertCreates(say("remind me to stretch at 21:15"), "Stretch", AssistantReminderDto(21, 15, false))
        assertCreates(say("create habit journal at night"), "Journal", AssistantReminderDto(21, 0, false))
        assertCreates(say("create a habit walk in the morning"), "Walk", AssistantReminderDto(8, 0, false))
        assertCreates(say("new habit called yoga at 6 am with an alarm"), "Yoga", AssistantReminderDto(6, 0, true))
    }

    @Test
    fun `bare hour asks AM or PM`() {
        val ask = say("create habit study at 7")!!
        assertEquals("7 AM or 7 PM?", ask.reply)
        assertCreates(say("PM", ask.next), "Study", AssistantReminderDto(19, 0, false))
        assertCreates(say("in the morning", ask.next), "Study", AssistantReminderDto(7, 0, false))
        assertCreates(say("pm", QuickState.AwaitingAmPm("Study", 12, 0, false)), "Study", AssistantReminderDto(12, 0, false))
    }

    @Test
    fun `no reminder creates the habit without one`() {
        assertCreates(say("no reminder", QuickState.AwaitingTime("Pray", false)), "Pray")
        assertCreates(say("no, at 9 pm", QuickState.AwaitingTime("Pray", false)), "Pray", AssistantReminderDto(21, 0, false))
    }

    @Test
    fun `finishing a known habit completes it`() {
        val a = say("I finished reading")!!
        assertEquals("complete_habit", a.action?.type)
        assertEquals(1L, a.action?.habitId)
        assertEquals(2L, say("mark drink water as done")!!.action?.habitId)
    }

    @Test
    fun `unsure cases go to the AI`() {
        assertNull(say("I didn't finish reading")) // negation
        assertNull(say("I finished my homework")) // unknown habit
        assertNull(say("create habit drink 8 glasses of water at 9 am")) // an amount
        assertNull(say("add a habit gym on monday and thursday at 6 pm")) // weekdays
        assertNull(say("create a habit to quit smoking")) // quitting
        assertNull(say("how am I doing this week?"))
        assertNull(say("something else entirely", QuickState.AwaitingTime("Pray", false)))
    }

    @Test
    fun `replies use the phone's clock format`() {
        val reply = say("remind me to read at 9 pm")!!.reply
        assertTrue(reply, reply.contains("9:00") && reply.contains("Read"))
    }
}
