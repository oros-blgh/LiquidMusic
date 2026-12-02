package com.liquidmusic.app.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import com.liquidmusic.app.data.AccentPreset
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.AudioQuality
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.data.ThemeStyle
import com.liquidmusic.app.ui.components.LiquidMark
import com.liquidmusic.app.ui.components.pressable
import com.liquidmusic.app.ui.components.rememberHaptics
import com.liquidmusic.app.ui.theme.LiquidColors

/**
 * The main settings page: the handful of choices most people want.
 * Everything else is on [AdvancedSettingsScreen].
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenAdvanced: () -> Unit, onOpenMoods: () -> Unit) {
    val context = LocalContext.current
    val equalizer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    val version = remember { appVersion(context) }
    // Bumped after anything is deleted, so the storage numbers are read again.
    var storageVersion by rememberSaveable { mutableIntStateOf(0) }

    SettingsPage("Settings", onBack) {
        item {
            SettingsSection("Look") {
                Column(Modifier.padding(16.dp)) {
                    Text("Accent colour", color = LiquidColors.OnPrimaryText, style = MaterialTheme.typography.bodyLarge)
                    Text("Used for buttons, the dock and what's playing", color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(14.dp))
                    AccentPicker(onCustom = onOpenAdvanced)
                }
                RowDivider()
                Column(Modifier.padding(16.dp)) {
                    Text("Background", color = LiquidColors.OnPrimaryText, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(12.dp))
                    BackgroundPicker()
                }
            }
        }

        item { SizeSection() }

        item {
            SettingsSection("Playback") {
                ChoiceSetting(
                    title = "Audio quality",
                    subtitle = "Higher quality uses more data",
                    options = AudioQuality.entries,
                    selected = Settings.audioQuality,
                    label = { it.label },
                    onSelect = { Settings.setAudioQuality(context, it) }
                )
                RowDivider()
                LinkSetting("Equalizer", "Bass, treble and presets, from your phone's sound settings") {
                    openEqualizer(context) { equalizer.launch(it) }
                }
                RowDivider()
                SwitchSetting(
                    "Keep playing similar songs",
                    "When your queue ends, Liquid continues with related music",
                    Settings.autoPlayRelated
                ) { Settings.setAutoPlayRelated(context, it) }
                RowDivider()
                SwitchSetting("Skip silence", "Jump over quiet gaps and long intros", Settings.skipSilence) {
                    Settings.setSkipSilence(context, it)
                }
                RowDivider()
                SwitchSetting("Download on Wi-Fi only", "Downloads wait until you're on Wi-Fi", Settings.wifiOnlyDownloads) {
                    Settings.setWifiOnlyDownloads(context, it)
                }
            }
        }

        item {
            SettingsSection("Make it yours") {
                LinkSetting("Moods", "Add, rename, reorder or hide the chips on Home", onClick = onOpenMoods)
                RowDivider()
                LinkSetting(
                    "Advanced settings",
                    "Player, scrub bar, queue, Home layout, covers, headphones and more",
                    onClick = onOpenAdvanced
                )
            }
        }

        item { StorageSection(storageVersion) { storageVersion++ } }

        item { DangerZone { storageVersion++ } }

        item { AboutCard(version) }
    }
}

/**
 * Colour swatches, with the selected colour's name underneath. A custom colour
 * (set in Advanced settings) appears as an extra, selected swatch.
 */
@Composable
private fun AccentPicker(onCustom: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val current = Settings.accent
    val preset = AccentPreset.entries.firstOrNull { sameColor(it.color, current) }
    val swatches = AccentPreset.entries.map { it.label to it.color } + if (preset == null) listOf("Custom" to current) else emptyList()

    Column {
        Row(Modifier.fillMaxWidth()) {
            swatches.forEach { (label, color) ->
                val selected = sameColor(color, current)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .pressable {
                                haptics.tick()
                                if (label == "Custom") onCustom() else Settings.setAccent(context, color)
                            }
                            .then(if (selected) Modifier.border(2.dp, LiquidColors.OnPrimaryText, CircleShape) else Modifier)
                            .padding(if (selected) 4.dp else 0.dp)
                            .clip(CircleShape)
                            .background(color),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) Icon(Icons.Default.Check, label, tint = LiquidColors.Base, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            preset?.label ?: "Custom colour",
            color = Settings.accent,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}

/** Three mini previews of the background styles. */
@Composable
private fun BackgroundPicker() {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val previews = mapOf(
        ThemeStyle.DEEP to (Color(0xFF07090D) to Color(0xFF151A24)),
        ThemeStyle.BLACK to (Color(0xFF000000) to Color(0xFF141414)),
        ThemeStyle.INK to (Color(0xFF0E0B09) to Color(0xFF1B1714))
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ThemeStyle.entries.forEach { style ->
            val (base, card) = previews.getValue(style)
            val selected = Settings.theme == style
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .border(2.dp, if (selected) Settings.accent else LiquidColors.SoftBorder, RoundedCornerShape(14.dp))
                    .clickable {
                        if (!selected) haptics.tick()
                        Settings.setTheme(context, style)
                    }
                    .background(base)
                    .padding(10.dp)
            ) {
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(4.dp)).background(card))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth(0.6f).height(10.dp).clip(RoundedCornerShape(4.dp)).background(card))
                Spacer(Modifier.height(10.dp))
                Text(
                    style.label,
                    color = Color.White,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun AboutCard(version: String) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LiquidMark(40.dp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Liquid Music $version", color = LiquidColors.OnPrimaryText, fontWeight = FontWeight.Bold)
            Text("Open source. Lyrics by LRCLIB.", color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Opens the phone's equalizer for Liquid's audio, or explains why it can't. */
private fun openEqualizer(context: Context, launch: (Intent) -> Unit) {
    if (AppState.audioSessionId == C.AUDIO_SESSION_ID_UNSET) {
        AppState.toast("Play a song first, then open the equalizer")
        return
    }
    val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
        .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, AppState.audioSessionId)
        .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
    try {
        launch(intent)
    } catch (e: ActivityNotFoundException) {
        AppState.toast("This phone doesn't have a built-in equalizer")
    }
}

internal fun sameColor(a: Color, b: Color) = (a.toArgb() and 0xFFFFFF) == (b.toArgb() and 0xFFFFFF)

internal fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / (1024.0 * 1024 * 1024))
    bytes < 1024L * 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "%.0f MB".format(bytes / (1024.0 * 1024))
}

private fun appVersion(context: Context): String =
    try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }
