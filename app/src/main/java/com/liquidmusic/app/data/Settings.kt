package com.liquidmusic.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** Surface palette. See ui/theme/Theme.kt for the actual colours. */
enum class ThemeStyle(val id: String, val label: String) {
    DEEP("deep", "Deep"),
    BLACK("midnight", "Black"),
    INK("ink", "Ink")
}

/** Streaming / download quality. [targetKbps] is what the stream picker aims for. */
enum class AudioQuality(val id: String, val label: String, val targetKbps: Int) {
    LOW("low", "Data saver", 64),
    MEDIUM("medium", "Normal", 128),
    HIGH("high", "High", 256)
}

/** Limits of the interface and text size sliders. */
object UiScale {
    const val MIN = 0.6f
    const val MAX = 1.35f
    const val TEXT_MIN = 0.8f
    const val TEXT_MAX = 1.3f

    /** Sizes saved by versions up to 2.8. */
    val Legacy = mapOf("small" to 0.9f, "large" to 1.1f, "larger" to 1.2f)

    /** "Auto": phones narrower than 400 dp get a proportionally smaller interface. */
    fun auto(smallestWidthDp: Int): Float =
        if (smallestWidthDp <= 0) 1f else (Math.round(smallestWidthDp / 400f * 20f) / 20f).coerceIn(0.75f, 1f)
}

/** The tab the app opens on. */
enum class StartScreen(val route: String, val label: String) {
    HOME("home", "Home"),
    SEARCH("search", "Search"),
    LIBRARY("library", "Library")
}

/** Named accent colours offered in Settings. Custom colours are possible too. */
enum class AccentPreset(val label: String, val color: Color) {
    MERCURY("Mercury", Color(0xFF4FD6C4)),
    AMBER("Amber", Color(0xFFE8B06A)),
    IRIS("Iris", Color(0xFFB18CFF)),
    SKY("Sky", Color(0xFF6CB4FF)),
    CORAL("Coral", Color(0xFFFF8A7A)),
    LIME("Lime", Color(0xFFB8E06A))
}

/**
 * Every user setting, backed by SharedPreferences and exposed as Compose state.
 *
 * Read anywhere (`Settings.skipSilence`); change through the setters, which
 * persist immediately. The playback service listens for changes to the keys
 * in [Key] that affect the player.
 */
object Settings {
    private const val FILE = "liquid_prefs"

    /** Preference keys. Don't rename: existing users' values are stored under these. */
    object Key {
        const val ACCENT = "accent_hex"
        const val THEME = "theme_variant"
        const val UI_SIZE = "ui_size" // up to 2.8
        const val UI_AUTO = "ui_auto"
        const val UI_SCALE = "ui_scale"
        const val TEXT_SCALE = "text_scale"
        const val ART_COLORS = "art_colors"
        const val REDUCE_MOTION = "reduce_motion"
        const val SHOW_MOODS = "show_moods"
        const val START_SCREEN = "start_screen"
        const val OFFLINE_BADGE = "offline_badge"
        const val QUALITY = "media_quality"
        const val SPEED = "playback_speed"
        const val SKIP_SILENCE = "skip_silence"
        const val AUTO_PLAY_RELATED = "auto_play_related"
        const val LYRICS_ON_OPEN = "lyrics_default_open"
        const val PAUSE_ON_DISCONNECT = "pause_on_disconnect"
        const val RESUME_ON_CONNECT = "resume_headphones"
        const val HAPTICS = "haptics"
        const val MINI_PLAYER_GESTURES = "mini_player_gestures"
        const val WIFI_ONLY = "wifi_only_downloads"
        const val DOWNLOAD_QUALITY = "download_quality"
        const val CACHE_MB = "cache_mb_int"
        const val STATS_OVERLAY = "stats_hud"
    }

    val DefaultAccent = AccentPreset.MERCURY.color
    const val DEFAULT_CACHE_MB = 512

    fun prefs(context: Context): SharedPreferences =
        (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---- Look ----
    var accent by mutableStateOf(DefaultAccent); private set
    var theme by mutableStateOf(ThemeStyle.DEEP); private set
    var uiAuto by mutableStateOf(true); private set
    var uiScale by mutableFloatStateOf(1f); private set
    var textScale by mutableFloatStateOf(1f); private set
    var artColors by mutableStateOf(true); private set
    var reduceMotion by mutableStateOf(false); private set
    var showMoods by mutableStateOf(true); private set
    var startScreen by mutableStateOf(StartScreen.HOME); private set
    var showOfflineBadge by mutableStateOf(true); private set

    // ---- Playback ----
    var audioQuality by mutableStateOf(AudioQuality.MEDIUM); private set
    var playbackSpeed by mutableFloatStateOf(1f); private set
    var skipSilence by mutableStateOf(false); private set
    var autoPlayRelated by mutableStateOf(true); private set
    var lyricsOnOpen by mutableStateOf(false); private set
    var pauseOnDisconnect by mutableStateOf(true); private set
    var resumeOnConnect by mutableStateOf(false); private set

    // ---- Controls ----
    var haptics by mutableStateOf(true); private set
    var miniPlayerGestures by mutableStateOf(true); private set

    // ---- Downloads & storage ----
    var wifiOnlyDownloads by mutableStateOf(false); private set
    /** Null means "same as streaming quality". */
    var downloadQuality by mutableStateOf<AudioQuality?>(null); private set
    var cacheMb by mutableIntStateOf(DEFAULT_CACHE_MB); private set

    // ---- Advanced ----
    var statsOverlay by mutableStateOf(false); private set

    /** Quality used for new downloads. */
    val effectiveDownloadQuality: AudioQuality get() = downloadQuality ?: audioQuality

    @Volatile private var loaded = false

    /** Loads saved values. Safe to call from the activity, service and workers; only runs once. */
    fun load(context: Context) {
        if (loaded) return
        val p = prefs(context)
        accent = parseHex(p.getString(Key.ACCENT, null)) ?: DefaultAccent
        theme = ThemeStyle.entries.firstOrNull { it.id == p.getString(Key.THEME, null) } ?: ThemeStyle.DEEP
        val legacy = UiScale.Legacy[p.getString(Key.UI_SIZE, null)]
        uiAuto = p.getBoolean(Key.UI_AUTO, legacy == null)
        uiScale = p.getFloat(Key.UI_SCALE, legacy ?: 1f).coerceIn(UiScale.MIN, UiScale.MAX)
        textScale = p.getFloat(Key.TEXT_SCALE, 1f).coerceIn(UiScale.TEXT_MIN, UiScale.TEXT_MAX)
        artColors = p.getBoolean(Key.ART_COLORS, true)
        reduceMotion = p.getBoolean(Key.REDUCE_MOTION, false)
        showMoods = p.getBoolean(Key.SHOW_MOODS, true)
        startScreen = StartScreen.entries.firstOrNull { it.route == p.getString(Key.START_SCREEN, null) } ?: StartScreen.HOME
        showOfflineBadge = p.getBoolean(Key.OFFLINE_BADGE, true)
        audioQuality = qualityOf(p.getString(Key.QUALITY, null)) ?: AudioQuality.MEDIUM
        playbackSpeed = p.getFloat(Key.SPEED, 1f)
        skipSilence = p.getBoolean(Key.SKIP_SILENCE, false)
        autoPlayRelated = p.getBoolean(Key.AUTO_PLAY_RELATED, true)
        lyricsOnOpen = p.getBoolean(Key.LYRICS_ON_OPEN, false)
        pauseOnDisconnect = p.getBoolean(Key.PAUSE_ON_DISCONNECT, true)
        resumeOnConnect = p.getBoolean(Key.RESUME_ON_CONNECT, false)
        haptics = p.getBoolean(Key.HAPTICS, true)
        miniPlayerGestures = p.getBoolean(Key.MINI_PLAYER_GESTURES, true)
        wifiOnlyDownloads = p.getBoolean(Key.WIFI_ONLY, false)
        downloadQuality = qualityOf(p.getString(Key.DOWNLOAD_QUALITY, null))
        cacheMb = p.getInt(Key.CACHE_MB, DEFAULT_CACHE_MB)
        statsOverlay = p.getBoolean(Key.STATS_OVERLAY, false)
        Prefs.load(p)
        Moods.load(context)
        loaded = true
    }

    /** Puts every setting back to how it was on first launch. Library, queue and downloads stay. */
    fun reset(context: Context) {
        val keys = listOf(
            Key.ACCENT, Key.THEME, Key.UI_SIZE, Key.UI_AUTO, Key.UI_SCALE, Key.TEXT_SCALE, Key.ART_COLORS,
            Key.REDUCE_MOTION, Key.SHOW_MOODS, Key.START_SCREEN, Key.OFFLINE_BADGE, Key.QUALITY, Key.SPEED,
            Key.SKIP_SILENCE, Key.AUTO_PLAY_RELATED, Key.LYRICS_ON_OPEN, Key.PAUSE_ON_DISCONNECT,
            Key.RESUME_ON_CONNECT, Key.HAPTICS, Key.MINI_PLAYER_GESTURES, Key.WIFI_ONLY, Key.DOWNLOAD_QUALITY,
            Key.CACHE_MB, Key.STATS_OVERLAY
        ) + Prefs.keys()
        // One edit per key, so the playback service hears about each change.
        keys.forEach { key -> prefs(context).edit().remove(key).apply() }
        Moods.reset(context)
        loaded = false
        downloadQuality = null
        load(context)
    }

    // ---- Setters (update state, then persist) ----

    fun setAccent(context: Context, color: Color) {
        accent = color
        edit(context) { putString(Key.ACCENT, "%06X".format(color.toArgb() and 0xFFFFFF)) }
    }

    fun setTheme(context: Context, value: ThemeStyle) {
        theme = value
        edit(context) { putString(Key.THEME, value.id) }
    }

    fun setUiScale(context: Context, auto: Boolean, scale: Float = uiScale) {
        uiAuto = auto
        uiScale = scale.coerceIn(UiScale.MIN, UiScale.MAX)
        edit(context) { putBoolean(Key.UI_AUTO, auto); putFloat(Key.UI_SCALE, uiScale); remove(Key.UI_SIZE) }
    }

    fun setTextScale(context: Context, scale: Float) {
        textScale = scale.coerceIn(UiScale.TEXT_MIN, UiScale.TEXT_MAX)
        edit(context) { putFloat(Key.TEXT_SCALE, textScale) }
    }

    fun setArtColors(context: Context, on: Boolean) { artColors = on; edit(context) { putBoolean(Key.ART_COLORS, on) } }
    fun setReduceMotion(context: Context, on: Boolean) { reduceMotion = on; edit(context) { putBoolean(Key.REDUCE_MOTION, on) } }
    fun setShowMoods(context: Context, on: Boolean) { showMoods = on; edit(context) { putBoolean(Key.SHOW_MOODS, on) } }
    fun setOfflineBadge(context: Context, on: Boolean) { showOfflineBadge = on; edit(context) { putBoolean(Key.OFFLINE_BADGE, on) } }

    fun setStartScreen(context: Context, value: StartScreen) {
        startScreen = value
        edit(context) { putString(Key.START_SCREEN, value.route) }
    }

    fun setAudioQuality(context: Context, value: AudioQuality) {
        audioQuality = value
        edit(context) { putString(Key.QUALITY, value.id) }
    }

    fun setSpeed(context: Context, speed: Float) { playbackSpeed = speed; edit(context) { putFloat(Key.SPEED, speed) } }
    fun setSkipSilence(context: Context, on: Boolean) { skipSilence = on; edit(context) { putBoolean(Key.SKIP_SILENCE, on) } }
    fun setAutoPlayRelated(context: Context, on: Boolean) { autoPlayRelated = on; edit(context) { putBoolean(Key.AUTO_PLAY_RELATED, on) } }
    fun setLyricsOnOpen(context: Context, on: Boolean) { lyricsOnOpen = on; edit(context) { putBoolean(Key.LYRICS_ON_OPEN, on) } }
    fun setPauseOnDisconnect(context: Context, on: Boolean) { pauseOnDisconnect = on; edit(context) { putBoolean(Key.PAUSE_ON_DISCONNECT, on) } }
    fun setResumeOnConnect(context: Context, on: Boolean) { resumeOnConnect = on; edit(context) { putBoolean(Key.RESUME_ON_CONNECT, on) } }
    fun setHaptics(context: Context, on: Boolean) { haptics = on; edit(context) { putBoolean(Key.HAPTICS, on) } }
    fun setMiniPlayerGestures(context: Context, on: Boolean) { miniPlayerGestures = on; edit(context) { putBoolean(Key.MINI_PLAYER_GESTURES, on) } }
    fun setWifiOnlyDownloads(context: Context, on: Boolean) { wifiOnlyDownloads = on; edit(context) { putBoolean(Key.WIFI_ONLY, on) } }
    fun setStatsOverlay(context: Context, on: Boolean) { statsOverlay = on; edit(context) { putBoolean(Key.STATS_OVERLAY, on) } }

    fun setDownloadQuality(context: Context, value: AudioQuality?) {
        downloadQuality = value
        edit(context) { if (value == null) remove(Key.DOWNLOAD_QUALITY) else putString(Key.DOWNLOAD_QUALITY, value.id) }
    }

    /** Takes effect the next time the app starts (the cache is opened once per process). */
    fun setCacheMb(context: Context, mb: Int) { cacheMb = mb; edit(context) { putInt(Key.CACHE_MB, mb) } }

    // ---- Helpers ----

    private fun edit(context: Context, block: SharedPreferences.Editor.() -> Unit) =
        prefs(context).edit().apply(block).apply()

    private fun qualityOf(id: String?) = AudioQuality.entries.firstOrNull { it.id == id }

    private fun parseHex(hex: String?): Color? =
        try { hex?.let { Color(android.graphics.Color.parseColor("#$it")) } } catch (e: IllegalArgumentException) { null }
}
