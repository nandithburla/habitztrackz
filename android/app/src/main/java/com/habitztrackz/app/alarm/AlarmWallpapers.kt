package com.habitztrackz.app.alarm

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.BitmapFactory
import java.io.File

/**
 * Alarm-screen backgrounds, stored in [com.habitztrackz.app.domain.model.HabitReminder.wallpaper]:
 * null (default), "builtin:<id>" for a built-in gradient, or an absolute path to an app-private image.
 */
object AlarmWallpapers {
    private const val BUILTIN = "builtin:"

    data class Gradient(val id: String, val name: String, val colors: List<Color>)

    val builtIns = listOf(
        Gradient("night", "Night", listOf(Color(0xFF0F172A), Color(0xFF1E3A8A), Color(0xFF312E81))),
        Gradient("sunrise", "Sunrise", listOf(Color(0xFFF97316), Color(0xFFDB2777), Color(0xFF7C3AED))),
        Gradient("ocean", "Ocean", listOf(Color(0xFF0E7490), Color(0xFF0369A1), Color(0xFF1E3A8A))),
        Gradient("forest", "Forest", listOf(Color(0xFF14532D), Color(0xFF15803D), Color(0xFF0F766E))),
        Gradient("berry", "Berry", listOf(Color(0xFF831843), Color(0xFF9D174D), Color(0xFF4C1D95))),
        Gradient("graphite", "Graphite", listOf(Color(0xFF111827), Color(0xFF374151), Color(0xFF111827)))
    )

    val default = builtIns.first()

    fun builtInValue(id: String) = BUILTIN + id

    fun gradientFor(value: String?): Gradient? =
        if (value.isNullOrBlank()) default
        else builtIns.firstOrNull { BUILTIN + it.id == value }

    fun isPhoto(value: String?) = !value.isNullOrBlank() && !value.startsWith(BUILTIN)

    fun label(value: String?): String = when {
        isPhoto(value) -> "Your photo"
        else -> gradientFor(value)?.name ?: default.name
    }
}

/** Fills the screen with the chosen wallpaper, darkened slightly so white text stays readable. */
@Composable
fun AlarmWallpaperBackground(value: String?, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val photo = remember(value) {
        if (AlarmWallpapers.isPhoto(value)) {
            runCatching { File(value!!).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.absolutePath)?.asImageBitmap() } }.getOrNull()
        } else null
    }
    val gradient = AlarmWallpapers.gradientFor(value) ?: AlarmWallpapers.default
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(gradient.colors))) {
        if (photo != null) {
            Image(photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        }
        content()
    }
}
