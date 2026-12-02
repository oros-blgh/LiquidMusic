package com.liquidmusic.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

data class LibraryTrack(
    val id: Long,
    val path: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val cover: String? = null,
    val favorite: Boolean = false,
    val duration: Int = 0,
    val sourceUrl: String? = null,
    val playCount: Int = 0
) {
    fun toTrack() = Track(
        title = title,
        artist = artist,
        url = sourceUrl ?: path,
        thumbnail = cover ?: "",
        duration = duration,
        // Liked-but-not-downloaded songs are stored with their web URL as the path.
        localPath = path.takeIf { isLocalUri(it) }
    )
}

data class Playlist(
    val id: Long,
    val name: String,
    val count: Int,
    /** Custom cover the user picked (absolute path or url), or null for auto mosaic. */
    val cover: String? = null,
    /** Up to four covers from the first songs, for the mosaic. */
    val tileCovers: List<String> = emptyList()
)

/**
 * App-wide SQLite database. Use [MusicDb.get]; never construct it directly.
 * All methods do disk I/O — call them off the main thread.
 */
class MusicDb private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "liquid_music.db", null, 7) {

    companion object {
        @Volatile private var instance: MusicDb? = null
        fun get(context: Context): MusicDb =
            instance ?: synchronized(this) {
                instance ?: MusicDb(context).also { instance = it }
            }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE tracks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                path TEXT UNIQUE,
                title TEXT,
                artist TEXT,
                album TEXT,
                cover TEXT,
                favorite INTEGER DEFAULT 0,
                duration INTEGER DEFAULT 0,
                source_url TEXT,
                play_count INTEGER DEFAULT 0,
                last_played INTEGER DEFAULT 0,
                added_at INTEGER DEFAULT 0
            )
        """)
        db.execSQL("CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT UNIQUE, cover TEXT)")
        db.execSQL("""
            CREATE TABLE playlist_tracks (
                playlist_id INTEGER,
                path TEXT,
                position INTEGER,
                title TEXT,
                artist TEXT,
                thumbnail TEXT,
                duration INTEGER DEFAULT 0,
                FOREIGN KEY(playlist_id) REFERENCES playlists(id)
            )
        """)
        db.execSQL("""
            CREATE TABLE queue (
                position INTEGER,
                title TEXT,
                artist TEXT,
                url TEXT,
                thumbnail TEXT,
                duration INTEGER DEFAULT 0,
                local_path TEXT
            )
        """)
        createHistory(db)
        createHidden(db)
        createIndexes(db)
    }

    /** Device songs the user removed, so a rescan doesn't bring them back. */
    private fun createHidden(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS hidden_paths (path TEXT PRIMARY KEY)")
    }

    private fun createHistory(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS history (
                url TEXT PRIMARY KEY,
                title TEXT,
                artist TEXT,
                thumbnail TEXT,
                duration INTEGER DEFAULT 0,
                local_path TEXT,
                play_count INTEGER DEFAULT 0,
                last_played INTEGER DEFAULT 0
            )
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_last ON history(last_played)")
    }

    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_favorite ON tracks(favorite)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_source ON tracks(source_url)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_playlist_tracks_pid ON playlist_tracks(playlist_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        fun addColumn(table: String, def: String) {
            try { db.execSQL("ALTER TABLE $table ADD COLUMN $def") } catch (_: Exception) { /* already there */ }
        }
        if (old < 3) {
            addColumn("queue", "duration INTEGER DEFAULT 0")
            addColumn("queue", "local_path TEXT")
        }
        if (old < 4) {
            addColumn("tracks", "source_url TEXT")
            addColumn("tracks", "play_count INTEGER DEFAULT 0")
            addColumn("tracks", "last_played INTEGER DEFAULT 0")
            addColumn("tracks", "added_at INTEGER DEFAULT 0")
            addColumn("playlist_tracks", "title TEXT")
            addColumn("playlist_tracks", "artist TEXT")
            addColumn("playlist_tracks", "thumbnail TEXT")
            addColumn("playlist_tracks", "duration INTEGER DEFAULT 0")
            db.execSQL("UPDATE tracks SET added_at = id WHERE added_at = 0")
        }
        if (old < 5) createHistory(db)
        if (old < 6) {
            try { db.execSQL("ALTER TABLE playlists ADD COLUMN cover TEXT") } catch (_: Exception) {}
        }
        if (old < 7) createHidden(db)
        createIndexes(db)
    }

    // ---------- Tracks ----------

    /** Inserts or updates a library track, keeping its favorite flag and play stats. */
    fun upsertTrack(
        path: String,
        title: String,
        artist: String,
        album: String = "",
        cover: String? = null,
        duration: Int = 0,
        sourceUrl: String? = null
    ) {
        val cv = ContentValues().apply {
            put("title", title)
            put("artist", artist)
            put("album", album)
            put("cover", cover)
            put("duration", duration)
            if (sourceUrl != null) put("source_url", sourceUrl)
        }
        val db = writableDatabase
        db.beginTransaction()
        try {
            val updated = db.update("tracks", cv, "path=?", arrayOf(path))
            if (updated == 0) {
                cv.put("path", path)
                cv.put("added_at", System.currentTimeMillis())
                db.insert("tracks", null, cv)
            }
            // A song that was liked while streaming and is now downloaded: keep the like, drop the stream row.
            if (sourceUrl != null && sourceUrl != path) {
                val wasLiked = db.rawQuery("SELECT favorite FROM tracks WHERE path=?", arrayOf(sourceUrl))
                    .use { c -> if (c.moveToFirst()) c.getInt(0) else -1 }
                if (wasLiked >= 0) {
                    if (wasLiked == 1) db.execSQL("UPDATE tracks SET favorite=1 WHERE path=?", arrayOf(path))
                    db.delete("tracks", "path=?", arrayOf(sourceUrl))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getTracks(favoritesOnly: Boolean = false, sort: LibrarySort = LibrarySort.TITLE): List<LibraryTrack> {
        val where = if (favoritesOnly) "WHERE favorite=1" else ""
        return readableDatabase.rawQuery("SELECT * FROM tracks $where ORDER BY ${sort.orderBy}", null)
            .use { c -> buildList { while (c.moveToNext()) add(c.toLibraryTrack()) } }
    }

    /** Map of source URL → local path for every downloaded song. */
    fun downloadedUrls(): Map<String, String> =
        readableDatabase.rawQuery(
            "SELECT source_url, path FROM tracks WHERE source_url IS NOT NULL AND path NOT LIKE 'http%'", null
        )
            .use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) } }

    /** Paths and source URLs of every liked song. */
    fun likedKeys(): Set<String> =
        readableDatabase.rawQuery("SELECT path, source_url FROM tracks WHERE favorite=1", null).use { c ->
            buildSet {
                while (c.moveToNext()) {
                    c.getString(0)?.let(::add)
                    c.getString(1)?.let(::add)
                }
            }
        }

    /**
     * Likes or unlikes any song. Streamed songs that aren't in the library yet are
     * added (with their web URL as path) so they show up under Liked songs.
     */
    fun setLiked(track: Track, liked: Boolean) {
        val db = writableDatabase
        val local = track.localPath ?: ""
        val rowPath = db.rawQuery(
            "SELECT path FROM tracks WHERE path=? OR path=? OR source_url=? LIMIT 1",
            arrayOf(local, track.url, track.url)
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
        when {
            rowPath != null && !liked && rowPath.startsWith("http") -> db.delete("tracks", "path=?", arrayOf(rowPath))
            rowPath != null -> db.execSQL("UPDATE tracks SET favorite=? WHERE path=?", arrayOf<Any>(if (liked) 1 else 0, rowPath))
            liked -> db.insert("tracks", null, ContentValues().apply {
                put("path", track.localPath ?: track.url)
                put("title", track.title)
                put("artist", track.artist)
                put("album", "")
                put("cover", track.thumbnail)
                put("duration", track.duration)
                put("favorite", 1)
                put("added_at", System.currentTimeMillis())
            })
        }
    }

    // ---------- Listening history (every song played, streamed or local) ----------

    fun recordHistory(t: Track) {
        val key = t.url.ifBlank { t.localPath ?: return }
        val now = System.currentTimeMillis()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("title", t.title)
                put("artist", t.artist)
                put("thumbnail", t.thumbnail)
                put("duration", t.duration)
                put("local_path", t.localPath)
                put("last_played", now)
            }
            if (db.update("history", cv, "url=?", arrayOf(key)) > 0) {
                db.execSQL("UPDATE history SET play_count = play_count + 1 WHERE url=?", arrayOf(key))
            } else {
                cv.put("url", key)
                cv.put("play_count", 1)
                db.insert("history", null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getHistory(limit: Int = 50, mostPlayed: Boolean = false): List<Track> =
        readableDatabase.rawQuery(
            "SELECT url, title, artist, thumbnail, duration, local_path FROM history ORDER BY " +
                (if (mostPlayed) "play_count DESC, last_played DESC" else "last_played DESC") + " LIMIT $limit",
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    Track(
                        url = c.getString(0) ?: "",
                        title = c.getString(1) ?: "Unknown",
                        artist = c.getString(2) ?: "",
                        thumbnail = c.getString(3) ?: "",
                        duration = c.getInt(4),
                        localPath = c.getString(5)
                    )
                )
            }
        }

    fun clearHistory() {
        writableDatabase.delete("history", null, null)
    }

    fun toggleFavorite(path: String) {
        writableDatabase.execSQL("UPDATE tracks SET favorite = 1 - favorite WHERE path=?", arrayOf(path))
    }

    fun recordPlay(key: String) {
        writableDatabase.execSQL(
            "UPDATE tracks SET play_count = play_count + 1, last_played = ? WHERE path = ? OR source_url = ?",
            arrayOf<Any>(System.currentTimeMillis(), key, key)
        )
    }

    /**
     * Removes a song from the library. Files the app owns (downloads, imports,
     * covers it saved) are deleted too; songs scanned from the device are only
     * removed from the list.
     */
    fun deleteTrack(context: Context, track: LibraryTrack) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // A removed download can still be streamed from history and the queue.
            track.sourceUrl?.takeIf { it.startsWith("http") }?.let { source ->
                val art = youtubeVideoId(source)?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" } ?: ""
                db.execSQL("UPDATE history SET local_path=NULL, thumbnail=? WHERE url=?", arrayOf<Any>(art, source))
                db.execSQL("UPDATE queue SET local_path=NULL, thumbnail=? WHERE url=?", arrayOf<Any>(art, source))
            }
            // An imported file with nowhere to stream from is gone for good: drop it from history.
            if (track.sourceUrl?.startsWith("http") != true && track.path.startsWith(Storage.root(context).absolutePath)) {
                db.delete("history", "url=?", arrayOf(track.path))
            }
            db.delete("tracks", "path=?", arrayOf(track.path))
            db.delete("playlist_tracks", "path=?", arrayOf(track.path))
            track.sourceUrl?.let { db.delete("playlist_tracks", "path=?", arrayOf(it)) }
            // Songs from the phone's media library would come back on the next scan.
            if (track.path.startsWith("content://")) {
                db.insertWithOnConflict("hidden_paths", null, ContentValues().apply { put("path", track.path) }, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        val appDir = Storage.root(context).absolutePath
        if (track.path.startsWith(appDir)) File(track.path).delete()
        track.cover?.let { c -> if (c.startsWith(appDir)) File(c).delete() }
    }

    /** The library entry for a song, matched by its file, its stream URL or the URL it was downloaded from. */
    fun findLibraryTrack(track: Track): LibraryTrack? {
        val keys = listOfNotNull(track.localPath, track.url.takeIf { it.isNotBlank() }).distinct()
        if (keys.isEmpty()) return null
        val marks = keys.joinToString(",") { "?" }
        val args = (keys + keys).toTypedArray()
        return readableDatabase.rawQuery(
            "SELECT * FROM tracks WHERE path IN ($marks) OR source_url IN ($marks) LIMIT 1", args
        ).use { c -> if (c.moveToFirst()) c.toLibraryTrack() else null }
    }

    /** Device songs the user removed from the library. */
    fun hiddenPaths(): Set<String> =
        readableDatabase.rawQuery("SELECT path FROM hidden_paths", null)
            .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }

    /** Lets a rescan add removed device songs again. Returns how many there were. */
    fun clearHiddenPaths(): Int = writableDatabase.delete("hidden_paths", null, null)

    /**
     * Deletes every downloaded and imported file. Downloaded songs stay liked and in
     * their playlists (they stream again); imported files are gone for good.
     * Playlist covers the user picked are kept.
     */
    fun deleteAppFiles(context: Context) {
        val root = Storage.root(context)
        val prefix = "${root.absolutePath}/%"
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.rawQuery("SELECT path, source_url, favorite, cover FROM tracks WHERE path LIKE ?", arrayOf(prefix)).use { c ->
                while (c.moveToNext()) {
                    val path = c.getString(0)
                    val source = c.getString(1)
                    if (source != null && source.startsWith("http")) {
                        val art = youtubeVideoId(source)?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" } ?: ""
                        db.execSQL("UPDATE playlist_tracks SET path=?, thumbnail=? WHERE path=?", arrayOf<Any>(source, art, path))
                        db.execSQL("UPDATE history SET local_path=NULL, thumbnail=? WHERE url=?", arrayOf<Any>(art, source))
                        db.execSQL("UPDATE queue SET local_path=NULL, thumbnail=? WHERE url=?", arrayOf<Any>(art, source))
                        if (c.getInt(2) == 1) {
                            db.execSQL(
                                "UPDATE OR REPLACE tracks SET path=?, cover=?, source_url=NULL WHERE path=?",
                                arrayOf<Any>(source, art, path)
                            )
                        } else db.delete("tracks", "path=?", arrayOf(path))
                    } else {
                        db.delete("playlist_tracks", "path=?", arrayOf(path))
                        db.delete("tracks", "path=?", arrayOf(path))
                    }
                }
            }
            db.delete("history", "url LIKE ?", arrayOf(prefix))
            db.delete("queue", "url LIKE ?", arrayOf(prefix))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        root.listFiles()?.filter { it.name != ".covers" }?.forEach { it.deleteRecursively() }
        Storage.covers(context).listFiles()?.filter { !it.name.startsWith("playlist_") }?.forEach { it.delete() }
    }

    // ---------- Queue ----------

    fun saveQueue(items: List<Track>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("queue", null, null)
            items.forEachIndexed { i, t ->
                db.insert("queue", null, ContentValues().apply {
                    put("position", i)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("url", t.url)
                    put("thumbnail", t.thumbnail)
                    put("duration", t.duration)
                    put("local_path", t.localPath)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun loadQueue(): List<Track> =
        readableDatabase.rawQuery(
            "SELECT title, artist, url, thumbnail, duration, local_path FROM queue ORDER BY position", null
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    Track(
                        title = c.getString(0) ?: "",
                        artist = c.getString(1) ?: "",
                        url = c.getString(2) ?: "",
                        thumbnail = c.getString(3) ?: "",
                        duration = c.getInt(4),
                        localPath = c.getString(5)
                    )
                )
            }
        }

    // ---------- Playlists ----------

    /** Creates a playlist. Returns its id, or -1 if a playlist with that name already exists. */
    fun createPlaylist(name: String): Long =
        writableDatabase.insertWithOnConflict(
            "playlists", null, ContentValues().apply { put("name", name) }, SQLiteDatabase.CONFLICT_IGNORE
        )

    fun getPlaylists(): List<Playlist> {
        val base = readableDatabase.rawQuery(
            """SELECT p.id, p.name, p.cover, COUNT(pt.path) FROM playlists p
               LEFT JOIN playlist_tracks pt ON pt.playlist_id = p.id
               GROUP BY p.id ORDER BY p.name COLLATE NOCASE""", null
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    Playlist(c.getLong(0), c.getString(1) ?: "", c.getInt(3), c.getString(2))
                )
            }
        }
        return base.map { it.copy(tileCovers = playlistTileCovers(it.id)) }
    }

    /** First few covers for a playlist's mosaic. Empty and blank entries are skipped. */
    fun playlistTileCovers(playlistId: Long, limit: Int = 4): List<String> =
        readableDatabase.rawQuery(
            """SELECT COALESCE(t.cover, pt.thumbnail)
               FROM playlist_tracks pt
               LEFT JOIN tracks t ON t.path = pt.path OR t.source_url = pt.path
               WHERE pt.playlist_id = ?
               ORDER BY pt.position LIMIT ?""",
            arrayOf(playlistId.toString(), limit.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) c.getString(0)?.takeIf { it.isNotBlank() }?.let(::add)
            }
        }

    /** Sets a playlist's custom cover (or clears it with null). */
    fun setPlaylistCover(id: Long, path: String?) {
        writableDatabase.update(
            "playlists", ContentValues().apply { put("cover", path) }, "id=?", arrayOf(id.toString())
        )
    }

    /** Adds a song (streamed or local) to a playlist. */
    fun addToPlaylist(playlistId: Long, track: Track) {
        val db = writableDatabase
        val pos = db.rawQuery(
            "SELECT COALESCE(MAX(position) + 1, 0) FROM playlist_tracks WHERE playlist_id = ?",
            arrayOf(playlistId.toString())
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        db.insert("playlist_tracks", null, ContentValues().apply {
            put("playlist_id", playlistId)
            put("path", track.localPath ?: track.url)
            put("position", pos)
            put("title", track.title)
            put("artist", track.artist)
            put("thumbnail", track.thumbnail)
            put("duration", track.duration)
        })
    }

    fun addAllToPlaylist(playlistId: Long, tracks: List<Track>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            tracks.forEach { addToPlaylist(playlistId, it) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Playlist songs, preferring library data. A streamed song that has since been
     * downloaded is returned with its local path so it plays offline.
     */
    fun getPlaylistTracks(playlistId: Long): List<Track> = getPlaylistEntries(playlistId).map { it.second }

    /** (position, song) pairs — the position identifies the entry for removal. */
    fun getPlaylistEntries(playlistId: Long): List<Pair<Int, Track>> =
        readableDatabase.rawQuery(
            """SELECT pt.path,
                      COALESCE(t.title, d.title, pt.title),
                      COALESCE(t.artist, d.artist, pt.artist),
                      COALESCE(t.cover, d.cover, pt.thumbnail),
                      COALESCE(t.duration, d.duration, pt.duration),
                      COALESCE(t.source_url, pt.path),
                      COALESCE(t.path, d.path),
                      pt.position
               FROM playlist_tracks pt
               LEFT JOIN tracks t ON t.path = pt.path
               LEFT JOIN tracks d ON d.source_url = pt.path
               WHERE pt.playlist_id = ?
               ORDER BY pt.position""",
            arrayOf(playlistId.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val path = c.getString(0) ?: continue
                    // A liked streamed song's "path" is its web address: that isn't a downloaded copy.
                    val local = c.getString(6)?.takeIf { isLocalUri(it) } ?: path.takeIf { isLocalUri(it) }
                    add(
                        c.getInt(7) to Track(
                            title = c.getString(1) ?: "Unknown",
                            artist = c.getString(2) ?: "",
                            url = c.getString(5) ?: path,
                            thumbnail = c.getString(3) ?: "",
                            duration = c.getInt(4),
                            localPath = local
                        )
                    )
                }
            }
        }

    fun removeFromPlaylist(playlistId: Long, position: Int) {
        writableDatabase.delete(
            "playlist_tracks", "playlist_id=? AND position=?",
            arrayOf(playlistId.toString(), position.toString())
        )
    }

    /** Returns false if another playlist already has that name. */
    fun renamePlaylist(id: Long, name: String): Boolean {
        val taken = readableDatabase.rawQuery(
            "SELECT 1 FROM playlists WHERE name=? AND id<>?", arrayOf(name, id.toString())
        ).use { it.moveToFirst() }
        if (taken) return false
        writableDatabase.update("playlists", ContentValues().apply { put("name", name) }, "id=?", arrayOf(id.toString()))
        return true
    }

    /** Ids of playlists that already contain this song (by web URL or local path). */
    fun playlistsContaining(track: Track): Set<Long> =
        readableDatabase.rawQuery(
            "SELECT DISTINCT playlist_id FROM playlist_tracks WHERE path=? OR path=?",
            arrayOf(track.url, track.localPath ?: track.url)
        ).use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }

    /** Every song the user has touched: library first, then listening history not in the library. */
    fun pickableSongs(): List<Track> {
        val lib = getTracks(sort = LibrarySort.RECENTLY_ADDED).map { it.toTrack() }
        val seen = lib.map { it.url }.toHashSet()
        return lib + getHistory(300).filter { seen.add(it.url) }
    }

    fun deletePlaylist(id: Long) {
        writableDatabase.delete("playlist_tracks", "playlist_id=?", arrayOf(id.toString()))
        writableDatabase.delete("playlists", "id=?", arrayOf(id.toString()))
    }

    private fun Cursor.toLibraryTrack(): LibraryTrack {
        fun str(n: String) = getColumnIndex(n).let { if (it >= 0) getString(it) else null }
        fun int(n: String) = getColumnIndex(n).let { if (it >= 0) getInt(it) else 0 }
        return LibraryTrack(
            id = getLong(getColumnIndexOrThrow("id")),
            path = str("path") ?: "",
            title = str("title") ?: "",
            artist = str("artist") ?: "",
            album = str("album") ?: "",
            cover = str("cover"),
            favorite = int("favorite") == 1,
            duration = int("duration"),
            sourceUrl = str("source_url"),
            playCount = int("play_count")
        )
    }
}
