package com.habitztrackz.app

import com.habitztrackz.app.feature.assistant.AssistantActionExecutor.Companion.iconFor
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantIconTest {
    @Test
    fun picksIconsFromHabitNames() {
        assertEquals("water", iconFor("Drink Water"))
        assertEquals("fitness", iconFor("Protein Intake"))
        assertEquals("fitness", iconFor("50 push-ups"))
        assertEquals("run", iconFor("Morning walk"))
        assertEquals("meditate", iconFor("Meditation"))
        assertEquals("book", iconFor("Read 20 pages"))
        assertEquals("block", iconFor("Quit smoking"))
        assertEquals("meds", iconFor("Take vitamins"))
    }

    @Test
    fun matchesWordStartsOnly() {
        assertEquals("check_circle", iconFor("Repeat vocabulary")) // contains "eat" but isn't about food
        assertEquals("music", iconFor("Piano practice")) // contains "no" but isn't about quitting
        assertEquals("check_circle", iconFor("Call mom"))
    }
}
