package com.liquidmusic.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.liquidmusic.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.liquidmusic.app.data.AppState

/**
 * Liquid Music palette.
 *
 * The identity is "deep water at midnight" — not Spotify's charcoal, not YouTube
 * Music's pure OLED black. The base has a slight cool-blue undertone so the UI
 * feels weighted rather than hollow. Two signature colors carry state:
 *
 *  - **Mercury** (turquoise) — primary actions, liked state, active tabs.
 *  - **Amber** — the "playing" accent and emotional highlights (lyrics, sleep timer).
 *
 * Text is warm ivory rather than pure white; muted type picks up a cool grey so
 * the contrast ladder reads as temperature-shifted, not just alpha-reduced.
 */
object LiquidColors {
    // Surface ladder — cool-black with a faint blue undertone.
    val Base = Color(0xFF07090D)           // true background
    val BaseElevated = Color(0xFF0F131A)   // app bars, snackbars
    val Elevated = Color(0xFF151A24)       // cards, bottom sheets, mini player
    val Recessed = Color(0xFF1F2632)       // placeholders, inputs, pressed states
    val Chip = Color(0x1AFFFFFF)           // translucent pill, ~10% white
    val ChipStrong = Color(0x29FFFFFF)     // selected or emphasized pill

    // Signature hues.
    val Mercury = Color(0xFF4FD6C4)        // primary, default accent
    val MercuryDeep = Color(0xFF1FA8A0)    // mercury pressed / darker shade
    val Amber = Color(0xFFE8B06A)          // playing state, lyrics highlight
    val AmberDeep = Color(0xFFB07840)

    // Text + divider ladder.
    val OnPrimaryText = Color(0xFFF2EEE4)  // warm ivory
    val Muted = Color(0xFF8891A0)          // cool grey secondary
    val SoftBorder = Color(0xFF232A37)
    val Danger = Color(0xFFE5725D)         // muted coral, never screaming
}

/** Bricolage Grotesque (OFL), bundled in res/font. One family for the whole app. */
val Bricolage = FontFamily(
    Font(R.font.bricolage_regular, FontWeight.Normal),
    Font(R.font.bricolage_medium, FontWeight.Medium),
    Font(R.font.bricolage_semibold, FontWeight.SemiBold),
    Font(R.font.bricolage_bold, FontWeight.Bold),
    Font(R.font.bricolage_extrabold, FontWeight.ExtraBold),
    Font(R.font.bricolage_extrabold, FontWeight.Black)
)

private val base = Typography().let { t ->
    fun TextStyle.b() = copy(fontFamily = Bricolage)
    Typography(
        displayLarge = t.displayLarge.b(), displayMedium = t.displayMedium.b(), displaySmall = t.displaySmall.b(),
        headlineLarge = t.headlineLarge.b(), headlineMedium = t.headlineMedium.b(), headlineSmall = t.headlineSmall.b(),
        titleLarge = t.titleLarge.b(), titleMedium = t.titleMedium.b(), titleSmall = t.titleSmall.b(),
        bodyLarge = t.bodyLarge.b(), bodyMedium = t.bodyMedium.b(), bodySmall = t.bodySmall.b(),
        labelLarge = t.labelLarge.b(), labelMedium = t.labelMedium.b(), labelSmall = t.labelSmall.b()
    )
}

/**
 * Typography. One family (the system default) used with real intent: display is
 * tight and bold, body is comfortable, labels are small and all-case (never
 * tracked-out all-caps — that's a generic "eyebrow" tell and this app doesn't
 * use it).
 */
private val LiquidTypography = Typography(
    // Big display: tight, dense, present. For the player's "Nothing playing", error states.
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),

    // Titles: content hierarchy, section headers inside screens.
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.3).sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),

    // Body + labels tuned for density — this is a list-heavy app.
    bodyLarge = base.bodyLarge,
    bodyMedium = base.bodyMedium.copy(fontSize = 14.sp),
    bodySmall = base.bodySmall.copy(fontSize = 13.sp),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = base.labelMedium,
    labelSmall = base.labelSmall
)

/** Section titles on Home ("Dive back in", "Quick picks"…). Tight, like a magazine headline. */
val SectionTitleStyle = TextStyle(fontFamily = Bricolage, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)

/**
 * The capped-small-label style used on section eyebrows ("MOOD", "RECOMMENDED").
 * Deliberately NOT all caps with wide tracking — that's a generic editorial trick.
 * Here it's small, warm ivory, with a very slight positive tracking.
 */
val EyebrowStyle = TextStyle(fontFamily = Bricolage, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)

@Composable
fun LiquidMusicTheme(content: @Composable () -> Unit) {
    val accent = AppState.accentColor
    val scheme = darkColorScheme(
        background = LiquidColors.Base,
        surface = LiquidColors.Base,
        surfaceContainer = LiquidColors.Elevated,
        surfaceContainerHigh = LiquidColors.Elevated,
        surfaceContainerLow = LiquidColors.Elevated,
        surfaceVariant = LiquidColors.Recessed,
        primary = accent,
        onPrimary = Color.Black,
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
