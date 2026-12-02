package com.liquidmusic.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One customisation option: Compose state backed by SharedPreferences. */
class Option<T>(
    val key: String,
    val default: T,
    private val read: (SharedPreferences) -> T,
    private val write: SharedPreferences.Editor.(String, T) -> Unit
) {
    var value by mutableStateOf(default)
        private set

    fun load(p: SharedPreferences) {
        value = try { read(p) } catch (e: ClassCastException) { default }
    }

    fun set(context: Context, new: T) {
        value = new
        Settings.prefs(context).edit().apply { write(key, new) }.apply()
    }
}

interface Choice { val label: String }

enum class CornerStyle(override val label: String, val factor: Float) : Choice {
    SHARP("Sharp", 0f), SOFT("Soft", 1f), ROUND("Round", 2.2f)
}

/** [maxPx] is the largest cover edge Liquid asks the server for. */
enum class CoverQuality(override val label: String, val maxPx: Int) : Choice {
    SAVER("Data saver", 480), SHARP("Sharp", 1080), MAX("Maximum", 1600)
}

enum class ScrubStyle(override val label: String) : Choice { LIQUID("Liquid wave"), BAR("Solid bar") }

enum class ScrubSize(override val label: String, val restDp: Float, val activeDp: Float) : Choice {
    SLIM("Slim", 5f, 16f), REGULAR("Regular", 9f, 22f), CHUNKY("Chunky", 15f, 30f)
}

/** What tapping a single song (in Search, Home or Related) does to the queue. */
enum class TapBehavior(override val label: String) : Choice {
    FRESH("New queue"), INSERT("Add to current"), LIST("Play the list")
}

enum class CounterStyle(override val label: String) : Choice { POSITION("3 of 20"), LEFT("17 left"), HIDDEN("Hidden") }

/** The newer customisation options. The original ones live in [Settings]. */
object Prefs {
    private val all = ArrayList<Option<*>>()

    private fun <T> register(o: Option<T>) = o.also { all.add(it) }
    private fun bool(key: String, default: Boolean) =
        register(Option(key, default, { it.getBoolean(key, default) }, { k, v -> putBoolean(k, v) }))
    private fun int(key: String, default: Int) =
        register(Option(key, default, { it.getInt(key, default) }, { k, v -> putInt(k, v) }))
    private inline fun <reified E : Enum<E>> choice(key: String, default: E) =
        register(Option(key, default,
            { p -> enumValues<E>().firstOrNull { it.name == p.getString(key, null) } ?: default },
            { k, v -> putString(k, v.name) }))

    // Look
    val corners = choice("corner_style", CornerStyle.SOFT)
    val coverQuality = choice("cover_quality", CoverQuality.SHARP)

    // Player
    val scrubStyle = choice("scrub_style", ScrubStyle.LIQUID)
    val scrubSize = choice("scrub_size", ScrubSize.REGULAR)
    val fineScrub = bool("scrub_fine", true)
    val tapToSeek = bool("scrub_tap", true)
    val showRemaining = bool("time_remaining", false)
    val skipButtons = bool("skip_buttons", true)
    val skipSeconds = int("skip_seconds", 10)
    val doubleTapSeek = bool("double_tap_seek", true)
    val swipeArt = bool("swipe_art", true)
    val marquee = bool("title_marquee", true)
    val keepScreenOn = bool("keep_screen_on", false)
    val counter = choice("queue_counter", CounterStyle.POSITION)

    // Mini player
    val miniProgress = bool("mini_progress", true)
    val miniLike = bool("mini_like", true)
    val miniNext = bool("mini_next", true)

    // Home
    val homeRecent = bool("home_recent", true)
    val homeQuick = bool("home_quick", true)
    val homeLibrary = bool("home_library", true)
    val homeFavourites = bool("home_favourites", true)

    // Queue
    val tapBehavior = choice("tap_behavior", TapBehavior.FRESH)
    /** Played songs kept when similar songs are appended; -1 keeps them all. */
    val keepPlayed = int("keep_played", 10)

    fun load(p: SharedPreferences) = all.forEach { it.load(p) }
    fun keys(): List<String> = all.map { it.key }
}
