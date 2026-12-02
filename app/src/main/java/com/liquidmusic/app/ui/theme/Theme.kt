package com.liquidmusic.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.liquidmusic.app.R
import com.liquidmusic.app.data.AccentPreset
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.data.ThemeStyle

/** The surface colours of one background style. */
private data class Surfaces(
    val base: Color,
    val elevated: Color,
    val recessed: Color,
    val border: Color,
    val text: Color,
    val muted: Color
)

private val Deep = Surfaces(
    base = Color(0xFF07090D),
    elevated = Color(0xFF151A24),
    recessed = Color(0xFF1F2632),
    border = Color(0xFF232A37),
    text = Color(0xFFF2EEE4),
    muted = Color(0xFF8891A0)
)

private val Black = Surfaces(
    base = Color(0xFF000000),
    elevated = Color(0xFF141414),
    recessed = Color(0xFF1F1F1F),
    border = Color(0xFF262626),
    text = Color(0xFFF5F5F5),
    muted = Color(0xFF9A9A9A)
)

private val Ink = Surfaces(
    base = Color(0xFF0E0B09),
    elevated = Color(0xFF1B1714),
    recessed = Color(0xFF27211C),
    border = Color(0xFF2F2822),
    text = Color(0xFFF4ECE0),
    muted = Color(0xFF9D9285)
)

/**
 * Liquid Music colours.
 *
 * Surfaces follow the Background setting (Deep, Black or Ink). The brand
 * colours, Mercury and Amber, are fixed; the user's accent is in
 * [Settings.accent]. These are read during composition, so changing the
 * setting recolours the app immediately.
 */
object LiquidColors {
    private val surfaces: Surfaces
        get() = when (Settings.theme) {
            ThemeStyle.DEEP -> Deep
            ThemeStyle.BLACK -> Black
            ThemeStyle.INK -> Ink
        }

    val Base: Color get() = surfaces.base
    val Elevated: Color get() = surfaces.elevated
    val Recessed: Color get() = surfaces.recessed
    val SoftBorder: Color get() = surfaces.border
    val OnPrimaryText: Color get() = surfaces.text
    val Muted: Color get() = surfaces.muted

    /** Translucent fill for idle chips and pills. */
    val Chip = Color(0x1AFFFFFF)

    val Mercury = AccentPreset.MERCURY.color
    val Amber = AccentPreset.AMBER.color
    val Danger = Color(0xFFE5725D)
}

/** Bricolage Grotesque (OFL), bundled in res/font, used for all text in the app. */
val Bricolage = FontFamily(
    Font(R.font.bricolage_regular, FontWeight.Normal),
    Font(R.font.bricolage_medium, FontWeight.Medium),
    Font(R.font.bricolage_semibold, FontWeight.SemiBold),
    Font(R.font.bricolage_bold, FontWeight.Bold),
    Font(R.font.bricolage_extrabold, FontWeight.ExtraBold),
    Font(R.font.bricolage_extrabold, FontWeight.Black)
)

private val LiquidTypography: Typography = Typography().run {
    fun TextStyle.liquid() = copy(fontFamily = Bricolage)
    Typography(
        displayLarge = displayLarge.liquid(),
        displayMedium = displayMedium.liquid(),
        displaySmall = displaySmall.liquid(),
        headlineLarge = headlineLarge.liquid().copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
        headlineMedium = headlineMedium.liquid().copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
        headlineSmall = headlineSmall.liquid().copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        titleLarge = titleLarge.liquid().copy(fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.3).sp),
        titleMedium = titleMedium.liquid().copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
        titleSmall = titleSmall.liquid().copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = bodyLarge.liquid(),
        bodyMedium = bodyMedium.liquid().copy(fontSize = 14.sp),
        bodySmall = bodySmall.liquid().copy(fontSize = 13.sp),
        labelLarge = labelLarge.liquid().copy(fontWeight = FontWeight.SemiBold),
        labelMedium = labelMedium.liquid(),
        labelSmall = labelSmall.liquid()
    )
}

/** Big section titles ("Dive back in", "Your library"…). */
val SectionTitleStyle = TextStyle(
    fontFamily = Bricolage,
    fontSize = 24.sp,
    fontWeight = FontWeight.ExtraBold,
    letterSpacing = (-0.6).sp
)

@Composable
fun LiquidMusicTheme(content: @Composable () -> Unit) {
    val accent = Settings.accent
    val scheme = darkColorScheme(
        background = LiquidColors.Base,
        surface = LiquidColors.Base,
        surfaceContainer = LiquidColors.Elevated,
        surfaceContainerHigh = LiquidColors.Elevated,
        surfaceContainerHighest = LiquidColors.Recessed,
        surfaceContainerLow = LiquidColors.Elevated,
        surfaceVariant = LiquidColors.Recessed,
        primary = accent,
        onPrimary = LiquidColors.Base,
        secondary = accent,
        secondaryContainer = LiquidColors.Recessed,
        onSecondaryContainer = LiquidColors.OnPrimaryText,
        onBackground = LiquidColors.OnPrimaryText,
        onSurface = LiquidColors.OnPrimaryText,
        onSurfaceVariant = LiquidColors.Muted,
        outline = LiquidColors.SoftBorder,
        error = LiquidColors.Danger
    )
    MaterialTheme(colorScheme = scheme, typography = LiquidTypography, content = content)
}
