package com.liquidmusic.app.ui.screens.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.AudioQuality
import com.liquidmusic.app.data.CornerStyle
import com.liquidmusic.app.data.CounterStyle
import com.liquidmusic.app.data.CoverQuality
import com.liquidmusic.app.data.Option
import com.liquidmusic.app.data.Prefs
import com.liquidmusic.app.data.ScrubSize
import com.liquidmusic.app.data.ScrubStyle
import com.liquidmusic.app.data.TapBehavior
import com.liquidmusic.app.data.MusicDb
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.data.StartScreen
import com.liquidmusic.app.ui.components.ConfirmDialog
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
private val SKIP_SECONDS = listOf(5, 10, 15, 30)
private val KEEP_PLAYED = listOf(0, 10, 50, -1)
private val CACHE_SIZES = listOf(256, 512, 1024, 2048)

/** Every setting that isn't on the main Settings page. */
@Composable
fun AdvancedSettingsScreen(onBack: () -> Unit, onOpenMoods: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmHistory by remember { mutableStateOf(false) }

    SettingsPage("Advanced", onBack) {
        item {
            SettingsSection("Custom colour") {
                CustomColorEditor()
            }
        }

        item {
            SettingsSection("Look and feel") {
                SwitchSetting(
                    "Colour from album art",
                    "Tint the player and mini player with the song's cover colours",
                    Settings.artColors
                ) { Settings.setArtColors(context, it) }
                RowDivider()
                SwitchSetting("Reduce motion", "Replace slides and springs with quick fades", Settings.reduceMotion) {
                    Settings.setReduceMotion(context, it)
                }
                RowDivider()
                SwitchSetting("Downloaded badge", "Mark songs that play without internet", Settings.showOfflineBadge) {
                    Settings.setOfflineBadge(context, it)
                }
                RowDivider()
                ChoiceSetting(
                    title = "Open the app on",
                    subtitle = "Takes effect next time you open Liquid",
                    options = StartScreen.entries,
                    selected = Settings.startScreen,
                    label = { it.label },
                    onSelect = { Settings.setStartScreen(context, it) }
                )
            }
        }

        item {
            SettingsSection("Covers") {
                ChoiceSetting(
                    title = "Cover quality",
                    subtitle = "How large a picture Liquid asks for. Bigger uses more data.",
                    options = CoverQuality.entries,
                    selected = Prefs.coverQuality.value,
                    label = { it.label },
                    onSelect = { Prefs.coverQuality.set(context, it) }
                )
                RowDivider()
                ChoiceSetting(
                    title = "Cover corners",
                    options = CornerStyle.entries,
                    selected = Prefs.corners.value,
                    label = { it.label },
                    onSelect = { Prefs.corners.set(context, it) }
                )
            }
        }

        item {
            SettingsSection("Home") {
                LinkSetting("Moods", "Add, rename, reorder or hide mood chips", onClick = onOpenMoods)
                RowDivider()
                OptionSwitch("Dive back in", "Recently played tiles", Prefs.homeRecent)
                RowDivider()
                OptionSwitch("Keep going", "Songs like the last one you played", Prefs.homeQuick)
                RowDivider()
                OptionSwitch("Your library", "Shortcuts to likes, downloads and playlists", Prefs.homeLibrary)
                RowDivider()
                OptionSwitch("Your favourites", "The songs you play most", Prefs.homeFavourites)
            }
        }

        item {
            SettingsSection("Scrub bar") {
                ChoiceSetting(
                    title = "Style",
                    options = ScrubStyle.entries,
                    selected = Prefs.scrubStyle.value,
                    label = { it.label },
                    onSelect = { Prefs.scrubStyle.set(context, it) }
                )
                RowDivider()
                ChoiceSetting(
                    title = "Thickness",
                    options = ScrubSize.entries,
                    selected = Prefs.scrubSize.value,
                    label = { it.label },
                    onSelect = { Prefs.scrubSize.set(context, it) }
                )
                RowDivider()
                OptionSwitch("Fine scrubbing", "While dragging, slide up or down to move more slowly", Prefs.fineScrub)
                RowDivider()
                OptionSwitch("Tap to jump", "Turn off if you hit the bar by accident", Prefs.tapToSeek)
                RowDivider()
                OptionSwitch("Time remaining", "Show what's left instead of the song length", Prefs.showRemaining)
                RowDivider()
                OptionSwitch("Skip buttons", "Small back and forward buttons under the bar", Prefs.skipButtons)
                RowDivider()
                OptionSwitch("Double tap the cover", "Left half goes back, right half goes forward", Prefs.doubleTapSeek)
                RowDivider()
                ChoiceSetting(
                    title = "Skip length",
                    options = SKIP_SECONDS,
                    selected = Prefs.skipSeconds.value,
                    label = { "$it s" },
                    onSelect = { Prefs.skipSeconds.set(context, it) }
                )
            }
        }

        item {
            SettingsSection("Player") {
                ChoiceSetting(
                    title = "Speed",
                    options = SPEEDS,
                    selected = SPEEDS.firstOrNull { it == Settings.playbackSpeed } ?: 1f,
                    label = { if (it == 1f) "1×" else "$it×" },
                    onSelect = { Settings.setSpeed(context, it) }
                )
                RowDivider()
                OptionSwitch("Swipe the cover to skip", null, Prefs.swipeArt)
                RowDivider()
                OptionSwitch("Scrolling titles", "Long song names glide instead of being cut off", Prefs.marquee)
                RowDivider()
                OptionSwitch("Keep screen on", "While music plays with the player open", Prefs.keepScreenOn)
                RowDivider()
                ChoiceSetting(
                    title = "Queue counter",
                    subtitle = "At the top of the player. Tap it to open the queue.",
                    options = CounterStyle.entries,
                    selected = Prefs.counter.value,
                    label = { it.label },
                    onSelect = { Prefs.counter.set(context, it) }
                )
                RowDivider()
                SwitchSetting("Open lyrics with the player", "Show lyrics first when you open Now playing", Settings.lyricsOnOpen) {
                    Settings.setLyricsOnOpen(context, it)
                }
            }
        }

        item {
            SettingsSection("Queue", footer = "Playlists, albums and your library always play as a list.") {
                ChoiceSetting(
                    title = "Tapping a single song",
                    subtitle = when (Prefs.tapBehavior.value) {
                        TapBehavior.FRESH -> "Starts a new queue with it, then similar songs"
                        TapBehavior.INSERT -> "Slips it into the queue you already have"
                        TapBehavior.LIST -> "Queues the whole list you tapped it in"
                    },
                    options = TapBehavior.entries,
                    selected = Prefs.tapBehavior.value,
                    label = { it.label },
                    onSelect = { Prefs.tapBehavior.set(context, it) }
                )
                RowDivider()
                ChoiceSetting(
                    title = "Played songs to keep",
                    subtitle = "Trimmed when Liquid adds similar songs to the end",
                    options = KEEP_PLAYED,
                    selected = Prefs.keepPlayed.value,
                    label = { if (it < 0) "All" else "$it" },
                    onSelect = { Prefs.keepPlayed.set(context, it) }
                )
            }
        }

        item {
            SettingsSection("Mini player") {
                OptionSwitch("Progress line", null, Prefs.miniProgress)
                RowDivider()
                OptionSwitch("Like button", null, Prefs.miniLike)
                RowDivider()
                OptionSwitch("Next button", null, Prefs.miniNext)
                RowDivider()
                SwitchSetting("Gestures", "Swipe sideways to skip, down to stop", Settings.miniPlayerGestures) {
                    Settings.setMiniPlayerGestures(context, it)
                }
            }
        }

        item {
            SettingsSection("Headphones and controls") {
                SwitchSetting("Pause when headphones disconnect", null, Settings.pauseOnDisconnect) {
                    Settings.setPauseOnDisconnect(context, it)
                }
                RowDivider()
                SwitchSetting(
                    "Resume when headphones connect",
                    "Wired, USB or Bluetooth",
                    Settings.resumeOnConnect
                ) { Settings.setResumeOnConnect(context, it) }
                RowDivider()
                SwitchSetting("Haptic feedback", "Small vibrations when you tap controls", Settings.haptics) {
                    Settings.setHaptics(context, it)
                }
            }
        }

        item {
            SettingsSection("Downloads and storage", footer = "Cache size changes apply the next time Liquid starts.") {
                ChoiceSetting(
                    title = "Download quality",
                    options = listOf<AudioQuality?>(null) + AudioQuality.entries,
                    selected = Settings.downloadQuality,
                    label = { it?.label ?: "Same" },
                    onSelect = { Settings.setDownloadQuality(context, it) }
                )
                RowDivider()
                ChoiceSetting(
                    title = "Stream cache",
                    subtitle = "Songs you've streamed recently, kept for instant replays",
                    options = CACHE_SIZES,
                    selected = CACHE_SIZES.firstOrNull { it == Settings.cacheMb } ?: Settings.DEFAULT_CACHE_MB,
                    label = { if (it >= 1024) "${it / 1024} GB" else "$it MB" },
                    onSelect = { Settings.setCacheMb(context, it) }
                )
                RowDivider()
                ActionSetting(
                    "Bring back removed phone songs",
                    "Songs from your phone that you removed come back on the next scan"
                ) {
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { MusicDb.get(context).clearHiddenPaths() }
                        AppState.toast(if (n == 0) "No removed songs to bring back" else "Rescan your phone in Library to add them again")
                    }
                }
                RowDivider()
                ActionSetting("Clear search history") {
                    Settings.prefs(context).edit().remove(AppState.Key.RECENT_SEARCHES).apply()
                    AppState.toast("Search history cleared")
                }
                RowDivider()
                ActionSetting(
                    "Clear listening history",
                    "Resets Dive back in, Keep going and Your favourites on Home",
                    destructive = true
                ) { confirmHistory = true }
            }
        }

        item {
            SettingsSection("For the curious") {
                SwitchSetting(
                    "Stats overlay",
                    "Show codec, bitrate and buffer on the player",
                    Settings.statsOverlay
                ) { Settings.setStatsOverlay(context, it) }
            }
        }
    }

    if (confirmHistory) {
        ConfirmDialog(
            title = "Clear listening history?",
            text = "Home's suggestions start from scratch. Your library and playlists are kept.",
            confirmLabel = "Clear",
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) { MusicDb.get(context).clearHistory() }
                    AppState.onLibraryChanged(context)
                    AppState.toast("Listening history cleared")
                }
            },
            onDismiss = { confirmHistory = false }
        )
    }
}

@Composable
private fun OptionSwitch(title: String, subtitle: String?, option: Option<Boolean>) {
    val context = LocalContext.current
    SwitchSetting(title, subtitle, option.value) { option.set(context, it) }
}

/** Hue / saturation / brightness sliders with a live preview and the hex code. */
@Composable
private fun CustomColorEditor() {
    val context = LocalContext.current
    val start = remember { android.graphics.Color.valueOf(Settings.accent.toArgb()) }
    val hsv = remember {
        FloatArray(3).also { android.graphics.Color.RGBToHSV((start.red() * 255).toInt(), (start.green() * 255).toInt(), (start.blue() * 255).toInt(), it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1].coerceIn(0.2f, 1f)) }
    var brightness by remember { mutableFloatStateOf(hsv[2].coerceIn(0.4f, 1f)) }
    val preview = Color.hsv(hue, saturation, brightness)
    val hex = "#%06X".format(preview.toArgb() and 0xFFFFFF)

    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(preview))
            Spacer(Modifier.width(14.dp))
            Column {
                Text("Preview", color = LiquidColors.OnPrimaryText, style = MaterialTheme.typography.bodyLarge)
                Text(hex, color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(12.dp))
        LabeledSlider("Hue", hue, 0f..360f, preview) { hue = it }
        LabeledSlider("Saturation", saturation, 0.2f..1f, preview) { saturation = it }
        LabeledSlider("Brightness", brightness, 0.4f..1f, preview) { brightness = it }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    Settings.setAccent(context, preview)
                    AppState.toast("Accent colour updated")
                },
                colors = ButtonDefaults.buttonColors(containerColor = preview, contentColor = LiquidColors.Base)
            ) { Text("Use this colour", fontWeight = FontWeight.Bold) }
            OutlinedButton(onClick = { Settings.setAccent(context, Settings.DefaultAccent) }) {
                Text("Reset", color = LiquidColors.OnPrimaryText)
            }
        }
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, color: Color, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, color = LiquidColors.Muted, style = MaterialTheme.typography.labelMedium)
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = LiquidColors.Recessed
            )
        )
    }
}
