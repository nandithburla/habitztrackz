package com.habitztrackz.app.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitztrackz.app.domain.model.ThemeMode

// Brand & Semantic Palette
val JadePrimaryLight = Color(0xFF0F766E)
val JadeContainerLight = Color(0xFFCCFBF1)
val JadeOnContainerLight = Color(0xFF042F2E)
val EmberSecondaryLight = Color(0xFFD97706)
val EmberContainerLight = Color(0xFFFEF3C7)
val IndigoTertiaryLight = Color(0xFF4F46E5)
val IndigoContainerLight = Color(0xFFE0E7FF)

val JadePrimaryDark = Color(0xFF2DD4BF)
val JadeOnPrimaryDark = Color(0xFF042F2E)
val JadeContainerDark = Color(0xFF115E59)
val JadeOnContainerDark = Color(0xFFCCFBF1)
val EmberSecondaryDark = Color(0xFFFBBF24)
val EmberContainerDark = Color(0xFF451A03)
val IndigoTertiaryDark = Color(0xFF818CF8)
val IndigoContainerDark = Color(0xFF1E1B4B)

private val HabitzLightColorScheme = lightColorScheme(
    primary = JadePrimaryLight,
    onPrimary = Color.White,
    primaryContainer = JadeContainerLight,
    onPrimaryContainer = JadeOnContainerLight,
    secondary = EmberSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = EmberContainerLight,
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = IndigoTertiaryLight,
    onTertiary = Color.White,
    tertiaryContainer = IndigoContainerLight,
    onTertiaryContainer = Color(0xFF1E1B4B),
    background = Color(0xFFF3F4F6),
    onBackground = Color(0xFF101917),
    // Top bars share the page colour; cards and sheets sit on the white "container" layers.
    surface = Color(0xFFF3F4F6),
    onSurface = Color(0xFF101917),
    surfaceVariant = Color(0xFFECEEF1),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFECEEF1),
    onSurfaceVariant = Color(0xFF4B5C57),
    outline = Color(0xFFD2DDD9),
    outlineVariant = Color(0xFFE4ECE9),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val HabitzDarkColorScheme = darkColorScheme(
    primary = JadePrimaryDark,
    onPrimary = JadeOnPrimaryDark,
    primaryContainer = JadeContainerDark,
    onPrimaryContainer = JadeOnContainerDark,
    secondary = EmberSecondaryDark,
    onSecondary = Color(0xFF2E1500),
    secondaryContainer = EmberContainerDark,
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = IndigoTertiaryDark,
    onTertiary = Color(0xFF131138),
    tertiaryContainer = IndigoContainerDark,
    onTertiaryContainer = Color(0xFFC7D2FE),
    background = Color(0xFF0B0B0F),
    onBackground = Color(0xFFF2F2F5),
    surface = Color(0xFF0B0B0F),
    onSurface = Color(0xFFF2F2F5),
    surfaceVariant = Color(0xFF26262D),
    onSurfaceVariant = Color(0xFF9D9DA8),
    outline = Color(0xFF3B3B45),
    outlineVariant = Color(0xFF2A2A31),
    surfaceContainer = Color(0xFF18181D),
    surfaceContainerHigh = Color(0xFF202026),
    surfaceContainerHighest = Color(0xFF26262D),
    surfaceContainerLow = Color(0xFF131317),
    surfaceContainerLowest = Color(0xFF0B0B0F),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

@Immutable
data class HabitzSemanticColors(
    val statusCompleted: Color,
    val statusPartial: Color,
    val statusPending: Color,
    val statusSkipped: Color,
    val statusMissed: Color,
    val statusPaused: Color,
    val streakEmber: Color,
    val heatmapEmpty: Color,
    val heatmapLow: Color,
    val heatmapMid: Color,
    val heatmapHigh: Color,
    val heatmapFull: Color
)

val LightSemanticColors = HabitzSemanticColors(
    statusCompleted = Color(0xFF059669),
    statusPartial = Color(0xFF0284C7),
    statusPending = Color(0xFF64748B),
    statusSkipped = Color(0xFFD97706),
    statusMissed = Color(0xFFDC2626),
    statusPaused = Color(0xFF7C3AED),
    streakEmber = Color(0xFFD97706),
    heatmapEmpty = Color(0xFFE7EFEC),
    heatmapLow = Color(0xFFA7F3D0),
    heatmapMid = Color(0xFF34D399),
    heatmapHigh = Color(0xFF059669),
    heatmapFull = Color(0xFF065F46)
)

val DarkSemanticColors = HabitzSemanticColors(
    statusCompleted = Color(0xFF34D399),
    statusPartial = Color(0xFF38BDF8),
    statusPending = Color(0xFF94A3B8),
    statusSkipped = Color(0xFFFBBF24),
    statusMissed = Color(0xFFF87171),
    statusPaused = Color(0xFFA78BFA),
    streakEmber = Color(0xFFFBBF24),
    heatmapEmpty = Color(0xFF26262D),
    heatmapLow = Color(0xFF115E59),
    heatmapMid = Color(0xFF0F766E),
    heatmapHigh = Color(0xFF14B8A6),
    heatmapFull = Color(0xFF2DD4BF)
)

val LocalHabitzSemanticColors = staticCompositionLocalOf { LightSemanticColors }

object HabitzSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

private val HabitzTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.25).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
)

private val HabitzShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HabitzTrackzTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (isDark) HabitzDarkColorScheme else HabitzLightColorScheme
    val semanticColors = if (isDark) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalHabitzSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HabitzTypography,
            shapes = HabitzShapes,
            content = content
        )
    }
}

object HabitzTheme {
    val semantic: HabitzSemanticColors
        @Composable get() = LocalHabitzSemanticColors.current
}
