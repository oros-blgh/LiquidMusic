package com.liquidmusic.app.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.liquidmusic.app.data.Track
import com.liquidmusic.app.data.coverModel
import java.io.File

/** The single place where [Track] ↔ [MediaItem] conversion happens. */
object MediaItems {
    private const val K_URL = "lm_url"
    private const val K_LOCAL = "lm_local"
    private const val K_THUMB = "lm_thumb"
    private const val K_DUR = "lm_dur"

    fun fromTrack(track: Track): MediaItem {
        // A downloaded copy that has since been deleted: stream it instead.
        val gone = track.localPath?.let { it.startsWith("/") && !File(it).exists() } == true
        val t = if (gone && track.url.startsWith("http")) track.copy(localPath = null) else track
        val extras = Bundle().apply {
            putString(K_URL, t.url)
            putString(K_LOCAL, t.localPath)
            putString(K_THUMB, t.thumbnail)
            putInt(K_DUR, t.duration)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(t.title)
            .setArtist(t.artist)
            .setArtworkUri(coverModel(t.thumbnail)?.let(Uri::parse))
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setExtras(extras)
            .build()
        val p = t.playUri
        val uri = if (p.startsWith("/")) Uri.fromFile(File(p)) else Uri.parse(p)
        return MediaItem.Builder()
            .setMediaId(t.url.ifBlank { p })
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
    }

    /** Works on both sides: items from the player and items received by a controller (no URI there). */
    fun toTrack(item: MediaItem): Track {
        val m = item.mediaMetadata
        val e = m.extras
        return Track(
            title = m.title?.toString() ?: "Unknown",
            artist = m.artist?.toString() ?: "",
            url = e?.getString(K_URL) ?: item.mediaId,
            thumbnail = e?.getString(K_THUMB) ?: m.artworkUri?.toString() ?: "",
            duration = e?.getInt(K_DUR) ?: 0,
            localPath = e?.getString(K_LOCAL)
        )
    }
}
