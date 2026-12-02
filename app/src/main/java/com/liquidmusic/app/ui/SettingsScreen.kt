package com.liquidmusic.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.MusicDb
import com.liquidmusic.app.data.Storage
import com.liquidmusic.app.player.MediaCache
import com.liquidmusic.app.ui.theme.SectionTitleStyle
import androidx.compose.ui.unit.sp
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Palette of preset accents, led by Mercury (the app's own). Each is chosen so
// it reads well against the inky base — nothing too light, nothing too neon.
private val ACCENTS = listOf(
    LiquidColors.Mercury,      // Mercury (default)
    LiquidColors.Amber,        // Amber (warm)
    Color(0xFFA855F7),         // Iris
    Color(0xFF3B82F6),         // Sea
    Color(0xFFEC4899),         // Fuchsia
    Color(0xFFF97316),         // Ember
    Color(0xFF1DB954),          // Moss
    Color(0xFFEAB308)          // Sun
)

private fun sameColor(a: Color, b: Color) = (a.toArgb() and 0xFFFFFF) == (b.toArgb() and 0xFFFFFF)

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }
    var confirmHistory by remember { mutableStateOf(false) }
    var storageVersion by remember { mutableIntStateOf(0) }
    val sizes by produceState(0L to 0L, storageVersion, AppState.libraryVersion) {
        value = withContext(Dispatchers.IO) {
            Storage.sizeBytes(Storage.root(context)) to Storage.sizeBytes(MediaCache.dir(context))
        }
    }
    val version = remember {
        try { context.packageManager.getPackageInfo(context.packageName, 0).versionName } catch (e: Exception) { null } ?: ""
    }

    LazyColumn(
        Modifier.fillMaxSize().background(LiquidColors.Base),
        verticalArrangement = Arrangement.spacedBy(28.dp),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp)
    ) {
        item {
            Row(Modifier.statusBarsPadding().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
                    Icon(Icons.Default.ArrowBack, "Back", tint = LiquidColors.OnPrimaryText)
                }
                Text(
                    "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = LiquidColors.OnPrimaryText
                )
            }
        }

        // ---------- APPEARANCE ----------
        item {
            Section("Appearance", "How Liquid looks on your phone") {
                SettingRow("Accent color", "Used for primary actions and the current song") {
                    ACCENTS.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                            row.forEach { c ->
                                Box(
                                    Modifier.size(44.dp).clip(CircleShape).background(c)
                                        .pressable { AppState.setAccent(context, c) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (sameColor(c, AppState.accentColor)) {
                                        Icon(Icons.Default.Check, null, tint = Color.Black, modifier = Modifier.size(22.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                PickerRow(
                    label = "Background",
                    subtitle = "Deep is the signature inky navy",
                    selected = AppState.themeVariant,
                    options = listOf("deep" to "Deep", "midnight" to "Midnight", "ink" to "Ink"),
                    onPick = { AppState.setThemeVariant(context, it) }
                )
                CustomColorPicker()
            }
        }

        // ---------- PLAYBACK ----------
        item {
            Section("Playback", "How songs play back") {
                PickerRow(
                    label = "Audio quality",
                    subtitle = "Higher quality uses more data",
                    selected = AppState.mediaQuality,
                    options = listOf("low" to "Data saver", "medium" to "Normal", "high" to "High"),
                    onPick = { AppState.setMediaQuality(context, it) }
                )
                PickerRow(
                    label = "Loudness",
                    subtitle = "Keeps songs at a similar volume",
                    selected = AppState.normalizeLoudness,
                    options = listOf("off" to "Off", "quiet" to "Quiet", "normal" to "Normal", "loud" to "Loud"),
                    onPick = { AppState.setNormalizeLoudness(context, it) }
                )
                PickerRow(
                    label = "Speed",
                    subtitle = "Playback rate for all songs",
                    selected = AppState.playbackSpeed.toString(),
                    options = listOf("0.75" to "0.75×", "1.0" to "1.0×", "1.25" to "1.25×", "1.5" to "1.5×", "2.0" to "2.0×"),
                    onPick = { AppState.setSpeed(context, it.toFloat()) }
                )
                SwitchRow(
                    "Skip silence",
                    "Jumps over long quiet parts between songs",
                    AppState.skipSilence
                ) { AppState.setSkipSilence(context, it) }
                SwitchRow(
                    "Mono audio",
                    "Combines left and right channels",
                    AppState.monoAudio
                ) { AppState.setMono(context, it) }
                SwitchRow(
                    "Auto-play related",
                    "Keep playing similar songs when the queue ends",
                    AppState.autoPlayRelated
                ) { AppState.setAutoPlayRelated(context, it) }
            }
        }

        // ---------- HEADPHONES & CONTROLS ----------
        item {
            Section("Headphones & controls", "How Liquid reacts to the outside world") {
                SwitchRow(
                    "Resume on headphones",
                    "Start playing again when you reconnect a Bluetooth device",
                    AppState.resumeOnHeadphones
                ) { AppState.setResumeOnHeadphones(context, it) }
                SwitchRow(
                    "Haptic feedback",
                    "Short vibrations for liking, skipping, saving",
                    AppState.hapticsEnabled
                ) { AppState.setHaptics(context, it) }
                SwitchRow(
                    "Open lyrics by default",
                    "Show synced lyrics as soon as you open the player, when available",
                    AppState.lyricsOnOpen
                ) { AppState.setLyricsOnOpen(context, it) }
                SwitchRow(
                    "Downloaded badge in lists",
                    "A small drop shows next to songs that play offline",
                    AppState.showOfflineBadge
                ) { AppState.setOfflineBadge(context, it) }
            }
        }

        // ---------- DOWNLOADS & STORAGE ----------
        item {
            Section("Downloads & storage", "Local files and the stream cache") {
                SwitchRow(
                    "Download on Wi-Fi only",
                    "Downloads wait until you're on an unmetered network",
                    AppState.wifiOnlyDownloads
                ) { AppState.setWifiOnlyDownloads(context, it) }
                PickerRow(
                    label = "Download quality",
                    subtitle = "Can differ from streaming quality",
                    selected = AppState.downloadQuality,
                    options = listOf("same" to "Match stream", "low" to "Low", "medium" to "Medium", "high" to "High"),
                    onPick = { AppState.setDownloadQuality(context, it) }
                )
                Column(Modifier.padding(top = 6.dp)) {
                    Text("Cache size", color = LiquidColors.OnPrimaryText)
                    Text(
                        "Streaming cache is capped at ${AppState.cacheMb.toInt()} MB",
                        color = LiquidColors.Muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = AppState.cacheMb,
                        onValueChange = { AppState.setCacheMb(context, it) },
                        valueRange = 128f..2048f,
                        steps = 14,
                        colors = SliderDefaults.colors(
                            thumbColor = AppState.accentColor,
                            activeTrackColor = AppState.accentColor,
                            inactiveTrackColor = LiquidColors.Chip
                        )
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Downloads folder", color = LiquidColors.OnPrimaryText)
                        Text(
                            "${mb(sizes.first)} used · stream cache ${mb(sizes.second)}",
                            color = LiquidColors.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            Storage.root(context).absolutePath,
                            color = LiquidColors.Muted.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LiquidColors.Danger)
                    ) { Text("Delete downloads") }
                    OutlinedButton(
                        onClick = { confirmHistory = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LiquidColors.OnPrimaryText)
                    ) { Text("Clear history") }
                }
            }
        }

        // ---------- ADVANCED ----------
        item {
            Section("Advanced", "For when you want to see under the hood") {
                SwitchRow(
                    "Stats overlay",
                    "Shows codec, bitrate and buffer on the player",
                    AppState.statsHud
                ) { AppState.setStatsHud(context, it) }
            }
        }

        // ---------- ABOUT ----------
        item {
            Section("About", "What this is and where it came from") {
                Text(
                    "Liquid Music $version",
                    color = LiquidColors.OnPrimaryText,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "An open-source player for YouTube and local music. Lyrics by LRCLIB.",
                    color = LiquidColors.Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Delete all downloads?",
            text = "Every downloaded and imported song (${mb(sizes.first)}) will be deleted from this phone. Songs scanned from your phone's own library are not touched.",
            confirmLabel = "Delete",
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) { MusicDb.get(context).deleteAppFiles(context) }
                    AppState.onLibraryChanged(context)
                    storageVersion++
                    AppState.toast("Downloads deleted")
                }
            },
            onDismiss = { confirmClear = false }
        )
    }
    if (confirmHistory) {
        ConfirmDialog(
            title = "Clear listening history?",
            text = "Home's Listen again, Quick picks and Most played all come from this history. Your library is kept.",
            confirmLabel = "Clear",
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) { MusicDb.get(context).clearHistory() }
                    AppState.onLibraryChanged(context)
                    AppState.toast("History cleared")
                }
            },
            onDismiss = { confirmHistory = false }
        )
    }
}

private fun mb(bytes: Long) = String.format("%.1f MB", bytes / (1024.0 * 1024.0))

/** Grouping container that gives every section a quiet eyebrow + subtitle. */
@Composable
private fun Section(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            Text(title, style = SectionTitleStyle.copy(fontSize = 20.sp), color = LiquidColors.OnPrimaryText)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
        content()
    }
}

@Composable
private fun SettingRow(label: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(label, color = LiquidColors.OnPrimaryText)
        if (subtitle != null) Text(subtitle, color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

/**
 * Switch row that also toggles on a tap of the whole row. Rows are kept flat
 * (no cards, no borders) — the eyebrow + subtitle structure above is doing the
 * grouping work, and Spotify-style card-per-setting makes the screen feel busy.
 */
@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(pressedScale = 0.99f) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = LiquidColors.OnPrimaryText)
            Text(subtitle, color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = AppState.accentColor,
                checkedBorderColor = AppState.accentColor,
                uncheckedThumbColor = LiquidColors.Muted,
                uncheckedTrackColor = LiquidColors.Recessed,
                uncheckedBorderColor = LiquidColors.SoftBorder
            )
        )
    }
}

/**
 * Inline picker row: the current value is shown with a chevron that opens a
 * dropdown of options. This keeps the layout dense and avoids a sea of pills
 * for every multi-choice setting.
 */
@Composable
private fun PickerRow(
    label: String,
    subtitle: String,
    selected: String,
    options: List<Pair<String, String>>,
    onPick: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second ?: selected
    Box {
        Row(
            Modifier.fillMaxWidth().pressable(pressedScale = 0.99f) { open = true },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(label, color = LiquidColors.OnPrimaryText)
                Text(subtitle, color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
            Text(selectedLabel, color = AppState.accentColor, fontWeight = FontWeight.Medium)
            Icon(Icons.Default.ChevronRight, null, tint = LiquidColors.Muted, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { onPick(value); open = false },
                    trailingIcon = { if (value == selected) Icon(Icons.Default.Check, null) }
                )
            }
        }
    }
}

/** HSV sliders for people who want a specific custom accent. */
@Composable
private fun CustomColorPicker() {
    val context = LocalContext.current
    var hue by remember { mutableFloatStateOf(170f) }
    var sat by remember { mutableFloatStateOf(0.7f) }
    var value by remember { mutableFloatStateOf(0.85f) }
    val preview = Color.hsv(hue, sat, value)
    val sliderColors = SliderDefaults.colors(thumbColor = preview, activeTrackColor = preview)

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Custom accent", color = LiquidColors.OnPrimaryText)
        Text("Dial in any color — Mercury is the default", color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall)
        Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f, colors = sliderColors)
        Slider(value = sat, onValueChange = { sat = it }, valueRange = 0.2f..1f, colors = sliderColors)
        Slider(value = value, onValueChange = { value = it }, valueRange = 0.4f..1f, colors = sliderColors)
        Button(
            onClick = { AppState.setAccent(context, preview) },
            colors = ButtonDefaults.buttonColors(containerColor = preview, contentColor = Color.Black),
            modifier = Modifier.padding(top = 8.dp)
        ) { Text("Use this color") }
    }
}
