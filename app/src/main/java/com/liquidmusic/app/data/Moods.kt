package com.liquidmusic.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** A mood chip on Home: what it's called and what Liquid searches for when it's tapped. */
data class Mood(val name: String, val search: String, val visible: Boolean = true)

/** The user's mood chips. Editable in Settings → Home and moods. */
object Moods {
    private const val KEY = "moods_v1"

    val Defaults = listOf(
        Mood("Excited", "hype upbeat songs"),
        Mood("Cheerful", "happy feel good songs"),
        Mood("Joyful", "joyful uplifting songs"),
        Mood("Sad", "sad songs"),
        Mood("Bored", "fresh catchy songs to beat boredom"),
        Mood("Detached", "dreamy atmospheric songs"),
        Mood("Calm", "calm relaxing songs"),
        Mood("Romantic", "romantic love songs"),
        Mood("Nostalgic", "nostalgic throwback songs"),
        Mood("Angry", "angry rock and rap songs"),
        Mood("Focused", "instrumental focus music"),
        Mood("Rain", "sad indie rainy day")
    )

    var list by mutableStateOf(Defaults)
        private set

    fun load(context: Context) {
        val raw = Settings.prefs(context).getString(KEY, null)
        list = if (raw == null) Defaults else try {
            val a = JSONArray(raw)
            List(a.length()) { i ->
                val o = a.getJSONObject(i)
                Mood(o.getString("name"), o.getString("search"), o.optBoolean("visible", true))
            }
        } catch (e: Exception) {
            Defaults
        }
    }

    fun save(context: Context, moods: List<Mood>) {
        list = moods
        val a = JSONArray()
        moods.forEach { a.put(JSONObject().put("name", it.name).put("search", it.search).put("visible", it.visible)) }
        Settings.prefs(context).edit().putString(KEY, a.toString()).apply()
    }

    fun reset(context: Context) {
        Settings.prefs(context).edit().remove(KEY).apply()
        list = Defaults
    }
}
