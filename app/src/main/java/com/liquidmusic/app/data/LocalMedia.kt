package com.liquidmusic.app.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Importing single files and scanning the phone's own music library. */
object LocalMedia {

    /** Copies a picked file into the app's music folder and adds it to the library, using its tags. */
    suspend fun importFile(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        var copy: File? = null
        try {
            val resolver = context.contentResolver
            val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "imported"
            val ext = displayName.substringAfterLast('.', "").ifBlank { "m4a" }
            val baseName = displayName.substringBeforeLast('.')
            val dest = File(Storage.root(context), Storage.safeName(baseName, uri.toString(), ext))
            copy = dest
            resolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { input.copyTo(it) }
            } ?: return@withContext false

            var title = baseName
            var artist = "Unknown"
            var album = ""
            var durationSec = 0
            var cover: String? = null
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(dest.absolutePath)
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { title = it }
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let { artist = it }
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.let { album = it }
                durationSec = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L).div(1000).toInt()
                mmr.embeddedPicture?.let { bytes ->
                    val f = File(Storage.covers(context), dest.nameWithoutExtension + ".jpg")
                    f.writeBytes(bytes)
                    cover = f.absolutePath
                }
            } catch (_: Exception) {
            } finally {
                try { mmr.release() } catch (_: Exception) {}
            }
            MusicDb.get(context).upsertTrack(dest.absolutePath, title, artist, album, cover, durationSec)
            true
        } catch (e: Exception) {
            copy?.delete() // don't leave half a file behind
            false
        }
    }

    /**
     * Adds every song from the phone's media library (MediaStore) to the library.
     * Needs READ_MEDIA_AUDIO (Android 13+) or READ_EXTERNAL_STORAGE. Returns the number of songs found.
     */
    suspend fun scanDevice(context: Context): Int = withContext(Dispatchers.IO) {
        val db = MusicDb.get(context)
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION
        )
        val hidden = db.hiddenPaths()
        var count = 0
        context.contentResolver.query(
            collection, projection,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 30000",
            null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val path = ContentUris.withAppendedId(collection, id).toString()
                if (path in hidden) continue // removed by the user
                val albumId = c.getLong(4)
                val artist = c.getString(2)?.takeIf { it != MediaStore.UNKNOWN_STRING } ?: "Unknown"
                db.upsertTrack(
                    path = path,
                    title = c.getString(1) ?: "Unknown",
                    artist = artist,
                    album = c.getString(3) ?: "",
                    cover = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId).toString(),
                    duration = (c.getLong(5) / 1000).toInt()
                )
                count++
            }
        }
        count
    }
}
