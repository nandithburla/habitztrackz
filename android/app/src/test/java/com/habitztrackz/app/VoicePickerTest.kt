package com.habitztrackz.app

import com.habitztrackz.app.feature.assistant.VoiceInfo
import com.habitztrackz.app.feature.assistant.VoicePicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class VoicePickerTest {
    private fun v(name: String, lang: String, country: String, quality: Int, net: Boolean = false, missing: Boolean = false) =
        VoiceInfo(name, lang, country, quality, net, missing)

    private val voices = listOf(
        v("en-us-basic", "en", "US", 300),
        v("en-us-hq", "en", "US", 500),
        v("en-in-normal", "en", "IN", 300),
        v("en-in-hq-network", "en", "IN", 400, net = true),
        v("en-in-hq-local", "en", "IN", 400),
        v("en-in-best-missing", "en", "IN", 500, missing = true),
        v("hi-in", "hi", "IN", 500)
    )

    @Test fun prefersSameCountryThenQualityThenOffline() {
        val ranked = VoicePicker.rank(voices, Locale("en", "IN")).map { it.name }
        assertEquals(listOf("en-in-hq-local", "en-in-hq-network", "en-in-normal", "en-us-hq", "en-us-basic"), ranked)
    }

    @Test fun skipsVoicesThatAreNotDownloaded() {
        assertEquals("en-in-hq-local", VoicePicker.choose(voices, "", Locale("en", "IN"))?.name)
    }

    @Test fun usesHighestQualityWhenCountryHasNoVoice() {
        assertEquals("en-us-hq", VoicePicker.choose(voices, "", Locale("en", "GB"))?.name)
    }

    @Test fun keepsSavedVoiceAndFallsBackWhenItIsGone() {
        assertEquals("en-us-basic", VoicePicker.choose(voices, "en-us-basic", Locale("en", "IN"))?.name)
        assertEquals("en-in-hq-local", VoicePicker.choose(voices, "removed-voice", Locale("en", "IN"))?.name)
    }

    @Test fun fallsBackToEnglishForOtherLanguages() {
        // A Tamil phone in India gets Indian English when no Tamil voice is installed.
        assertEquals("en-in-hq-local", VoicePicker.choose(voices, "", Locale("ta", "IN"))?.name)
        assertEquals("en-us-hq", VoicePicker.choose(voices, "", Locale("fr", "FR"))?.name)
        assertNull(VoicePicker.choose(emptyList(), "", Locale.US))
    }

    @Test fun labelsAreReadable() {
        val labels = VoicePicker.options(voices, Locale("en", "IN")).map { it.label }
        assertEquals("India · Voice 1 · High quality", labels[0])
        assertEquals("India · Voice 2 · High quality · needs internet", labels[1])
        assertEquals("United States · Voice 1 · Very high quality", labels[3])
    }

    @Test fun speechSkipsEmojiAndMarkdown() {
        assertEquals("Done! Protein Intake is set.", VoicePicker.cleanForSpeech("**Done!** ✅ Protein Intake is set. 💪"))
    }
}
