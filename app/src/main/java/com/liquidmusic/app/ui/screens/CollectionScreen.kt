package com.liquidmusic.app.ui.screens

import com.liquidmusic.app.ui.components.*
import com.liquidmusic.app.ui.sheets.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class CollectionData(
    val title: String,
    val subtitle: String,
    val cover: String?,
    /** Identity art to draw in the header (liked / downloaded / history), or null. */
    val autoKind: String?,
    val tracks: List<Track>,
    val library: List<LibraryTrack?> = emptyList(),
    val playlistId: Long? = null,
    val positions: List<Int> = emptyList(),
    val isRemote: Boolean = false,
    /** When this collection represents an editable playlist, the Playlist row so its tile mosaic is available. */
    val playlist: Playlist? = null
)

/**
 * A list of songs with a big header: YouTube playlists ("yt"), your playlists
 * ("playlist"), "liked", "downloads", an "artist" in your library, an artist
 * from YouTube Music ("ytartist"), or "history".
 */
@Composable
fun CollectionScreen(
    kind: String,
    id: String?,
    onBack: () -> Unit,
    onSearch: (String) -> Unit,
    onAddSongs: (Long) -> Unit,
    onOpenPlaylist: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { MusicDb.get(context) }
    var data by remember { mutableStateOf<CollectionData?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var pickCoverFromMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // Online lists don't depend on your library, which changes every time a song starts.
    val reloadOn = if (kind == "yt" || kind == "ytartist") 0 else AppState.libraryVersion
    LaunchedEffect(kind, id, reloadOn) {
        try {
            data = withContext(Dispatchers.IO) { load(db, kind, id) }
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = if (kind == "yt" || kind == "ytartist") "Couldn't load this — check your connection" else "This list is no longer available"
        }
    }

    val d = data
    val tint = rememberCoverColor(d?.cover, fallback = Settings.accent.copy(alpha = 0.5f))

    // How far the header has scrolled away (0 = fully visible, 1 = gone).
    val headerProgress by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 650f).coerceIn(0f, 1f)
        }
    }
    val barAlpha by animateFloatAsState(if (headerProgress > 0.75f) 1f else 0f, label = "barAlpha")

    Box(Modifier.fillMaxSize().background(LiquidColors.Base)) {
        Box(
            Modifier.fillMaxWidth().height(480.dp)
                .graphicsLayer { alpha = 1f - headerProgress * 0.6f }
                .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.9f), LiquidColors.Base)))
        )

        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            // ---- Header (parallax) ----
            item(key = "header") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 56.dp, start = 24.dp, end = 24.dp)
                        .graphicsLayer {
                            val p = headerProgress
                            translationY = p * 160f
                            alpha = 1f - p
                            scaleX = 1f - p * 0.15f
                            scaleY = 1f - p * 0.15f
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (d == null) {
                        Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
                            if (error != null) Text(error!!, color = LiquidColors.Muted, textAlign = TextAlign.Center)
                            else SkeletonBox(Modifier.size(230.dp), corner = 10.dp)
                        }
                    } else {
                        val artModifier = Modifier.size(230.dp).clip(if (kind == "artist" || kind == "ytartist") CircleShape else RoundedCornerShape(14.dp))
                        val art: @Composable () -> Unit = {
                            when {
                                d.playlist != null -> PlaylistCoverFill(d.playlist, artModifier, shape = RoundedCornerShape(14.dp))
                                d.autoKind == "liked" -> LikedArt(artModifier)
                                d.autoKind == "downloaded" -> DownloadedArt(artModifier)
                                d.autoKind == "history" -> HistoryArt(artModifier)
                                else -> CoverFill(d.cover, artModifier, iconSize = 80.dp)
                            }
                        }
                        // Playlist: tap the art to pick a custom cover image.
                        val pid = d.playlistId
                        if (pid != null) {
                            val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                                if (uri == null) return@rememberLauncherForActivityResult
                                scope.launch {
                                    val path = withContext(Dispatchers.IO) { Storage.savePlaylistCover(context, pid, uri) }
                                    if (path != null) {
                                        withContext(Dispatchers.IO) { db.setPlaylistCover(pid, path) }
                                        AppState.onLibraryChanged(context)
                                        AppState.toast("Cover updated")
                                    } else {
                                        AppState.toast("Couldn't save that image")
                                    }
                                }
                            }
                            Box {
                                Box(Modifier.pressable { pickCover.launch("image/*") }) { art() }
                                // Small camera badge so people know the art is tappable.
                                Box(
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.6f)),
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Default.PhotoCamera, "Change cover", tint = Color.White, modifier = Modifier.size(18.dp)) }
                            }
                        } else {
                            art()
                        }
                        Spacer(Modifier.height(20.dp))
                        Text(d.title, style = MaterialTheme.typography.headlineSmall, color = Color.White, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text(d.subtitle, color = LiquidColors.Muted, textAlign = TextAlign.Center)
                    }
                }
            }
            if (d == null) {
                if (error == null) item { SkeletonList(5) }
                return@LazyColumn
            }

            // ---- Main actions: labelled, big Play first ----
            val playlistIdForActions = d.playlistId
            item(key = "actions") {
                Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ActionPill(Icons.Default.PlayArrow, "Play", primary = true, enabled = d.tracks.isNotEmpty(), onClick = { AppState.playQueue(d.tracks) })
                        ActionPill(Icons.Default.Shuffle, "Shuffle", enabled = d.tracks.isNotEmpty(), onClick = { AppState.playQueue(d.tracks, shuffled = true) },
                            modifier = Modifier.align(Alignment.CenterVertically))
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (playlistIdForActions != null) item {
                            ActionPill(Icons.Default.Add, "Add songs", onClick = { onAddSongs(playlistIdForActions) })
                        }
                        if (d.isRemote) item {
                            ActionPill(Icons.Default.LibraryAdd, "Save to library", onClick = {
                                scope.launch {
                                    val created = withContext(Dispatchers.IO) {
                                        db.createPlaylist(d.title).also { if (it >= 0) db.addAllToPlaylist(it, d.tracks) }
                                    }
                                    AppState.onLibraryChanged(context)
                                    if (created < 0) AppState.toast("You already have a playlist called “${d.title}”")
                                    else { AppState.toast("Saved to your playlists"); onOpenPlaylist(created) }
                                }
                            })
                        }
                        if (d.tracks.isNotEmpty()) {
                            item {
                                ActionPill(Icons.Default.Download, "Download", onClick = {
                                    val n = Downloads.enqueueAll(context, d.tracks)
                                    AppState.toast(if (n == 0) "Everything is already downloaded" else "Downloading $n songs")
                                })
                            }
                            item { ActionPill(Icons.Default.QueueMusic, "Add to queue", onClick = { AppState.addAllToQueue(d.tracks) }) }
                            if (d.playlistId == null && !d.isRemote) item {
                                ActionPill(Icons.Default.PlaylistAdd, "Save as playlist", onClick = { AppState.createPlaylist(d.tracks) })
                            }
                        }
                    }
                }
            }

            // ---- Empty playlist: make the next step obvious ----
            if (d.tracks.isEmpty()) {
                item(key = "empty") {
                    Column(
                        Modifier.fillMaxWidth().padding(24.dp).clip(RoundedCornerShape(16.dp)).background(LiquidColors.Elevated).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.QueueMusic, null, tint = LiquidColors.Muted, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (d.playlistId != null) "This playlist is empty" else "Nothing here yet",
                            color = Color.White, style = MaterialTheme.typography.titleMedium
                        )
                        val emptyPid = d.playlistId
                        if (emptyPid != null) {
                            Spacer(Modifier.height(4.dp))
                            Text("Pick songs from your library, or use ⋮ → Save to playlist on any song.", color = LiquidColors.Muted, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(16.dp))
                            ActionPill(Icons.Default.Add, "Add songs", primary = true, onClick = { onAddSongs(emptyPid) })
                        }
                    }
                }
            }

            itemsIndexed(d.tracks, key = { i, t -> "$i:${t.url}" }) { i, t ->
                SongRow(
                    t,
                    modifier = Modifier.animateItem(),
                    onClick = { AppState.playQueue(d.tracks, i) },
                    onMenu = { AppState.openSheet(t, d.library.getOrNull(i), d.playlistId, d.positions.getOrNull(i)) }
                )
            }
        }

        // ---- Top bar: back + title that fades in once the header scrolls away ----
        Row(
            Modifier
                .fillMaxWidth()
                .background(LiquidColors.Base.copy(alpha = barAlpha * 0.96f))
                .statusBarsPadding()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back", tint = Color.White) }
            Text(
                d?.title.orEmpty(),
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).graphicsLayer { alpha = barAlpha }
            )
            if (kind == "artist" && id != null) {
                TextButton(onClick = { onSearch(id) }) {
                    Icon(Icons.Default.Search, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Find online", color = Color.White)
                }
            }
            if (d?.playlistId != null) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Playlist options", tint = Color.White) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        val menuAddPid = d.playlistId
                        if (menuAddPid != null) DropdownMenuItem(text = { Text("Add songs") }, leadingIcon = { Icon(Icons.Default.Add, null) },
                            onClick = { menu = false; onAddSongs(menuAddPid) })
                        DropdownMenuItem(text = { Text("Change cover") }, leadingIcon = { Icon(Icons.Default.PhotoCamera, null) },
                            onClick = { menu = false; pickCoverFromMenu = true })
                        if (d.playlist?.cover != null) {
                            val plid = d.playlistId
                            DropdownMenuItem(text = { Text("Use auto mosaic") }, leadingIcon = { Icon(Icons.Default.GridView, null) },
                                onClick = {
                                    menu = false
                                    if (plid != null) scope.launch {
                                        withContext(Dispatchers.IO) { db.setPlaylistCover(plid, null) }
                                        AppState.onLibraryChanged(context)
                                    }
                                })
                        }
                        DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = { menu = false; renaming = true })
                        DropdownMenuItem(text = { Text("Delete playlist", color = LiquidColors.Danger) },
                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = LiquidColors.Danger) },
                            onClick = { menu = false; confirmDelete = true })
                    }
                }
            }
        }

        // Floating "Add songs" for non-empty playlists, visible while the header is out of view.
        val floatPid = d?.playlistId
        if (floatPid != null && d.tracks.isNotEmpty()) {
            AnimatedVisibility(
                visible = headerProgress >= 1f,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
            ) {
                ActionPill(Icons.Default.Add, "Add songs", primary = true, onClick = { onAddSongs(floatPid) })
            }
        }
    }

    val menuPid = d?.playlistId
    if (pickCoverFromMenu && menuPid != null) {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            pickCoverFromMenu = false
            if (uri != null) scope.launch {
                val path = withContext(Dispatchers.IO) { Storage.savePlaylistCover(context, menuPid, uri) }
                if (path != null) {
                    withContext(Dispatchers.IO) { db.setPlaylistCover(menuPid, path) }
                    AppState.onLibraryChanged(context)
                    AppState.toast("Cover updated")
                } else AppState.toast("Couldn't save that image")
            }
        }
        LaunchedEffect(Unit) { launcher.launch("image/*") }
    }

    val renamePid = d?.playlistId
    if (renaming && renamePid != null) {
        TextInputDialog(
            title = "Rename playlist",
            placeholder = "Playlist name",
            confirmLabel = "Save",
            initial = d.title,
            onConfirm = { name ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { db.renamePlaylist(renamePid, name) }
                    if (ok) AppState.onLibraryChanged(context) else AppState.toast("You already have a playlist called “$name”")
                }
                renaming = false
            },
            onDismiss = { renaming = false }
        )
    }
    val deletePid = d?.playlistId
    if (confirmDelete && deletePid != null) {
        ConfirmDialog(
            title = "Delete playlist?",
            text = "“${d.title}” will be deleted. The songs stay in your library.",
            confirmLabel = "Delete",
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        db.deletePlaylist(deletePid)
                        Storage.deletePlaylistCovers(context, deletePid)
                    }
                    AppState.onLibraryChanged(context)
                    AppState.toast("Playlist deleted")
                    onBack()
                }
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

private fun totalLabel(tracks: List<Track>): String {
    val sec = tracks.sumOf { it.duration.toLong() }
    if (sec <= 0) return ""
    val h = sec / 3600
    val m = (sec % 3600) / 60
    return if (h > 0) "$h hr $m min" else "$m min"
}

private fun subtitleOf(vararg parts: String) = parts.filter { it.isNotBlank() }.joinToString(" • ")

private suspend fun load(db: MusicDb, kind: String, id: String?): CollectionData = when (kind) {
    "yt" -> {
        val r = Extractor.resolveLink(id ?: error("missing url"))
        CollectionData(
            title = r.title ?: "Playlist",
            subtitle = subtitleOf("YouTube playlist", r.uploader, "${r.tracks.size} songs", totalLabel(r.tracks)),
            cover = r.thumbnail.ifBlank { r.tracks.firstOrNull()?.thumbnail },
            autoKind = null,
            tracks = r.tracks,
            isRemote = true
        )
    }
    "playlist" -> {
        val pid = id?.toLongOrNull() ?: error("bad id")
        val pl = db.getPlaylists().firstOrNull { it.id == pid } ?: error("playlist gone")
        val entries = db.getPlaylistEntries(pid)
        val tracks = entries.map { it.second }
        CollectionData(
            pl.name, subtitleOf("Your playlist", "${tracks.size} songs", totalLabel(tracks)),
            pl.cover, null, tracks,
            playlistId = pid, positions = entries.map { it.first }, playlist = pl
        )
    }
    "liked" -> {
        val lib = db.getTracks(favoritesOnly = true, sort = LibrarySort.RECENTLY_ADDED)
        val tracks = lib.map { it.toTrack() }
        CollectionData("Liked songs", subtitleOf("Auto playlist", "${tracks.size} songs", totalLabel(tracks)), null, "liked", tracks, lib)
    }
    "downloads" -> {
        val lib = db.getTracks(sort = LibrarySort.RECENTLY_ADDED).filter { !it.path.startsWith("http") }
        val tracks = lib.map { it.toTrack() }
        CollectionData("Downloaded", subtitleOf("Plays without internet", "${tracks.size} songs", totalLabel(tracks)), null, "downloaded", tracks, lib)
    }
    "artist" -> {
        val name = id ?: error("missing artist")
        val lib = db.getTracks(sort = LibrarySort.TITLE).filter { it.artist.equals(name, ignoreCase = true) }
        val tracks = lib.map { it.toTrack() }
        CollectionData(name, subtitleOf("Artist", "${tracks.size} songs in your library"), tracks.firstOrNull()?.thumbnail, null, tracks, lib)
    }
    "ytartist" -> {
        val name = id ?: error("missing artist")
        val tracks = Extractor.artistSongs(name)
        if (tracks.isEmpty()) error("no songs")
        CollectionData(
            name, subtitleOf("Artist", "${tracks.size} songs", totalLabel(tracks)),
            Extractor.artistPhoto(name) ?: tracks.first().thumbnail, null, tracks, isRemote = true
        )
    }
    "history" -> {
        val tracks = db.getHistory(200)
        CollectionData("Listening history", subtitleOf("${tracks.size} songs"), null, "history", tracks)
    }
    else -> error("unknown collection $kind")
}
