package com.habitztrackz.app.alarm

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import com.habitztrackz.app.R

/**
 * Alarm sounds, stored in [com.habitztrackz.app.domain.model.HabitReminder.soundUri]:
 * - null or blank: the phone's default alarm sound
 * - "builtin:<id>": a sound that ships with HabitzTrackz
 * - a content:// URI: a phone ringtone or the user's own audio file
 */
object AlarmSounds {
    private const val BUILTIN = "builtin:"

    data class BuiltIn(val id: String, val name: String, val resId: Int)

    val builtIns = listOf(
        BuiltIn("chime", "Chime", R.raw.alarm_chime),
        BuiltIn("bell", "Bell", R.raw.alarm_bell),
        BuiltIn("gentle", "Gentle", R.raw.alarm_gentle),
        BuiltIn("sunrise", "Sunrise", R.raw.alarm_sunrise),
        BuiltIn("digital", "Digital", R.raw.alarm_digital)
    )

    fun builtInValue(id: String) = BUILTIN + id

    fun isBuiltIn(value: String?) = value?.startsWith(BUILTIN) == true

    /** The URI to play; falls back to the default alarm (then ringtone) if nothing else is set. */
    fun resolve(context: Context, value: String?): Uri {
        if (!value.isNullOrBlank()) {
            if (isBuiltIn(value)) {
                builtIns.firstOrNull { BUILTIN + it.id == value }?.let {
                    return Uri.parse("android.resource://${context.packageName}/${it.resId}")
                }
            } else {
                return Uri.parse(value)
            }
        }
        return defaultAlarm()
    }

    fun defaultAlarm(): Uri =
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

    /** A short, human name for the current choice. */
    fun label(context: Context, value: String?): String {
        if (value.isNullOrBlank()) return "Default alarm"
        builtIns.firstOrNull { BUILTIN + it.id == value }?.let { return it.name }
        val uri = Uri.parse(value)
        return runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: "Custom sound"
    }
}
