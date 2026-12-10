package com.habitztrackz.app.feature.assistant

import java.util.Locale

/** A text-to-speech voice, reduced to what we need to rank it (keeps the logic free of Android classes). */
data class VoiceInfo(
    val name: String,
    val language: String,
    val country: String,
    /** android.speech.tts.Voice quality: 100 (very low) to 500 (very high). */
    val quality: Int,
    val requiresNetwork: Boolean,
    /** The engine lists the voice but its data is not downloaded yet. */
    val notInstalled: Boolean
)

/** A voice the user can pick, with a readable label. */
data class VoiceOption(val name: String, val label: String)

object VoicePicker {
    const val SAMPLE = "Hi! I'll remind you to drink water every day at 8 AM."

    /**
     * Voices for the user's language, best first: the same country (for example Indian English on an
     * Indian phone), then the highest quality, then voices that work offline.
     */
    fun rank(voices: List<VoiceInfo>, locale: Locale): List<VoiceInfo> {
        val usable = voices.filter { !it.notInstalled && it.language.isNotBlank() }
        val language = locale.language.lowercase()
        val sameLanguage = usable.filter { it.language.lowercase() == language }
            .ifEmpty { usable.filter { it.language.lowercase() == "en" } }
        val country = locale.country.uppercase()
        return sameLanguage.sortedWith(
            compareByDescending<VoiceInfo> { country.isNotEmpty() && it.country.uppercase() == country }
                .thenByDescending { it.quality }
                .thenBy { it.requiresNetwork }
                .thenBy { it.name }
        )
    }

    /** The user's saved voice if it still exists, otherwise the best one; null leaves the engine default. */
    fun choose(voices: List<VoiceInfo>, savedName: String, locale: Locale): VoiceInfo? {
        if (savedName.isNotBlank()) voices.firstOrNull { it.name == savedName && !it.notInstalled }?.let { return it }
        return rank(voices, locale).firstOrNull()
    }

    /** Up to [limit] ranked voices, labelled like "India · Voice 2 · Very high quality". */
    fun options(voices: List<VoiceInfo>, locale: Locale, limit: Int = 12): List<VoiceOption> {
        val perCountry = mutableMapOf<String, Int>()
        return rank(voices, locale).take(limit).map { v ->
            val region = if (v.country.isBlank()) Locale(v.language).getDisplayLanguage(Locale.ENGLISH)
            else Locale(v.language, v.country).getDisplayCountry(Locale.ENGLISH).ifBlank { v.country }
            val n = perCountry.merge(region, 1, Int::plus)
            val parts = mutableListOf("$region · Voice $n", qualityLabel(v.quality))
            if (v.requiresNetwork) parts += "needs internet"
            VoiceOption(v.name, parts.joinToString(" · "))
        }
    }

    private fun qualityLabel(quality: Int) = when {
        quality >= 500 -> "Very high quality"
        quality >= 400 -> "High quality"
        quality >= 300 -> "Standard"
        else -> "Basic"
    }

    /** Removes emoji and markdown symbols so they are not read out loud. */
    fun cleanForSpeech(text: String): String = text
        .replace(Regex("[*_#`~>|]"), "")
        .replace(Regex("[\\p{So}\\p{Cs}\\uFE0F\\u200D]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
}
