package com.ryhandd.searchscreenshot.ui

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ryhandd.searchscreenshot.R

/** Paper and ink, with one accent: the yellow marker. */
@Immutable
data class Palette(
    val paper: Color,
    val surface: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val message: Color,
    val onMessage: Color,
    val marker: Color = Color(0xFFFFE04A),
    val onMarker: Color = Color(0xFF14181F),
)

private val Light = Palette(
    paper = Color(0xFFF7F9FB),
    surface = Color(0xFFFFFFFF),
    ink = Color(0xFF14181F),
    muted = Color(0xFF5A6470),
    line = Color(0xFFDBE1E7),
    message = Color(0xFF14181F),
    onMessage = Color(0xFFF7F9FB),
)

private val Dark = Palette(
    paper = Color(0xFF14171C),
    surface = Color(0xFF1D2127),
    ink = Color(0xFFEEF1F4),
    muted = Color(0xFFA3ADB8),
    line = Color(0xFF2F363F),
    message = Color(0xFF2F363F),
    onMessage = Color(0xFFEEF1F4),
)

private val LocalPalette = staticCompositionLocalOf { Light }

val palette: Palette
    @Composable get() = LocalPalette.current

@OptIn(ExperimentalTextApi::class)
private fun weight(w: FontWeight) =
    Font(R.font.schibsted_grotesk, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))

private val Grotesk = FontFamily(weight(FontWeight.Normal), weight(FontWeight.Medium), weight(FontWeight.SemiBold))

private fun style(size: Int, line: Int, w: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Grotesk, fontSize = size.sp, lineHeight = line.sp, fontWeight = w)

private val Type = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = Grotesk),
        displayMedium = displayMedium.copy(fontFamily = Grotesk),
        displaySmall = displaySmall.copy(fontFamily = Grotesk),
        headlineLarge = style(32, 38, FontWeight.SemiBold),
        headlineMedium = style(26, 32, FontWeight.SemiBold),
        headlineSmall = style(22, 28, FontWeight.SemiBold),
        titleLarge = style(20, 26, FontWeight.SemiBold),
        titleMedium = style(17, 24, FontWeight.SemiBold),
        titleSmall = style(15, 20, FontWeight.SemiBold),
        bodyLarge = style(17, 25),
        bodyMedium = style(15, 22),
        bodySmall = style(14, 20),
        labelLarge = style(16, 22, FontWeight.SemiBold),
        labelMedium = style(14, 18, FontWeight.Medium),
        labelSmall = style(13, 17, FontWeight.Medium),
    )
}

@Composable
fun Theme.isDark(): Boolean = when (this) {
    Theme.PHONE -> isSystemInDarkTheme()
    Theme.LIGHT -> false
    Theme.DARK -> true
}

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) Dark else Light
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = p.ink,
        onPrimary = p.paper,
        primaryContainer = p.marker,
        onPrimaryContainer = p.onMarker,
        secondary = p.ink,
        onSecondary = p.paper,
        secondaryContainer = p.marker,
        onSecondaryContainer = p.onMarker,
        background = p.paper,
        onBackground = p.ink,
        surface = p.paper,
        onSurface = p.ink,
        surfaceVariant = p.surface,
        onSurfaceVariant = p.muted,
        surfaceContainerLowest = p.paper,
        surfaceContainerLow = p.paper,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surface,
        surfaceContainerHighest = p.line,
        outline = p.muted,
        outlineVariant = p.line,
        inverseSurface = p.message,
        inverseOnSurface = p.onMessage,
        inversePrimary = p.marker,
        surfaceTint = Color.Transparent,
    )
    // Parts of the library ask for the setting of the phone, which may be the other one.
    val phone = LocalConfiguration.current
    val own = remember(phone, dark) {
        Configuration(phone).apply {
            val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or night
        }
    }
    CompositionLocalProvider(LocalPalette provides p, LocalConfiguration provides own) {
        MaterialTheme(colorScheme = scheme, typography = Type, content = content)
    }
}
