package com.liquidmusic.app.data

import android.content.Context
import android.os.Environment
import java.io.File

/** Where the app keeps its own files. Everything lives in app-specific storage (no permission needed). */
object Storage {
    fun root(context: Context): File =
        File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir, "LiquidMusic")
            .apply { mkdirs() }

    fun covers(context: Context): File = File(root(context), ".covers").apply { mkdirs() }

    /** File-system-safe name that keeps non-Latin letters (á, ő, 日本語…) and avoids collisions via [key]. */
    fun safeName(title: String, key: String, ext: String): String {
        val base = title
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim().trim('.')
            .take(80)
            .ifBlank { "track" }
        val id = videoId(key) ?: Integer.toHexString(key.hashCode())
        return "$base [$id].$ext"
    }

    fun videoId(url: String): String? =
        Regex("(?:v=|youtu\\.be/|/shorts/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)

    fun sizeBytes(dir: File): Long =
        if (dir.exists()) dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L

    /**
     * Copies a picked image into the covers folder as the playlist's cover.
     * Returns the saved file's absolute path, or null if the image couldn't be read.
     * Names include a timestamp so new picks don't collide with a cached old file.
     */
    fun savePlaylistCover(context: android.content.Context, playlistId: Long, uri: android.net.Uri): String? = try {
        val dir = covers(context)
        // Old cover(s) for this playlist: remove them (Coil keys on the file path, so the UI shows the new one).
        dir.listFiles()?.filter { it.name.startsWith("playlist_${playlistId}_") }?.forEach { it.delete() }
        val file = File(dir, "playlist_${playlistId}_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        if (file.length() > 100) file.absolutePath else { file.delete(); null }
    } catch (e: Exception) {
        null
    }
}
