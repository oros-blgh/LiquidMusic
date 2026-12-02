package com.liquidmusic.app.ui.screens

import com.liquidmusic.app.ui.components.*
import com.liquidmusic.app.ui.sheets.*

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Last-loaded library, so returning to the tab shows it instantly. */
private object LibraryCache {
    var loaded = false
    var tracks: List<LibraryTrack> = emptyList()
    var playlists: List<Playlist> = emptyList()
}

private enum class LibFilter(val label: String) {
    PLAYLISTS("Playlists"), SONGS("Songs"), LIKED("Liked"), DOWNLOADED("Downloaded"), ARTISTS("Artists")
}

@Composable
fun LibraryScreen(
    onOpenCollection: (kind: String, id: String?) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { MusicDb.get(context) }

    var filter by rememberSaveable { mutableStateOf<LibFilter?>(null) }
    var sort by rememberSaveable { mutableStateOf(LibrarySort.RECENTLY_ADDED) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var all by remember { mutableStateOf(LibraryCache.tracks) }
    var playlists by remember { mutableStateOf(LibraryCache.playlists) }
    var loaded by remember { mutableStateOf(LibraryCache.loaded) }
    var showSort by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val haptics = rememberHaptics()

    // Multi-select: long-press a song to start, tap to add or remove more.
    var selectedPaths by remember { mutableStateOf(emptySet<String>()) }
    var confirmRemove by remember { mutableStateOf(false) }
    val selecting = selectedPaths.isNotEmpty()
    fun toggleSelected(path: String) {
        selectedPaths = if (path in selectedPaths) selectedPaths - path else selectedPaths + path
    }
    BackHandler(enabled = selecting) { selectedPaths = emptySet() }
    // A different list on screen means a different selection.
    LaunchedEffect(filter, query) { selectedPaths = emptySet() }

    LaunchedEffect(sort, AppState.libraryVersion) {
        val (t, p) = withContext(Dispatchers.IO) { db.getTracks(sort = sort) to db.getPlaylists() }
        all = t
        playlists = p
        loaded = true
        LibraryCache.tracks = t
        LibraryCache.playlists = p
        LibraryCache.loaded = true
        // Drop removed songs from the selection.
        val paths = t.mapTo(HashSet()) { it.path }
        selectedPaths = selectedPaths.filterTo(HashSet()) { it in paths }
    }

    val downloads by remember { Downloads.observe(context) }.collectAsState(initial = emptyList())
    val visibleDownloads = downloads.filter { it.isActive || it.state == WorkInfo.State.FAILED }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            AppState.toast("Importing ${uris.size} file(s)…")
            val ok = uris.count { LocalMedia.importFile(context, it) }
            AppState.onLibraryChanged(context)
            AppState.toast(if (ok == uris.size) "Imported $ok song(s)" else "Imported $ok of ${uris.size}")
        }
    }
    val scanPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            AppState.toast("Permission needed to find music on your phone")
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            AppState.toast("Scanning your music…")
            val n = try { LocalMedia.scanDevice(context) } catch (e: Exception) { -1 }
            AppState.onLibraryChanged(context)
            AppState.toast(if (n < 0) "Scan failed" else "Found $n songs on this phone")
        }
    }

    fun matches(t: LibraryTrack) = query.isBlank() ||
        t.title.contains(query, true) || t.artist.contains(query, true) || t.album.contains(query, true)

    val liked = all.filter { it.favorite }
    val offline = all.filter { !it.path.startsWith("http") }
    val songs: List<LibraryTrack> = when (filter) {
        LibFilter.SONGS -> all
        LibFilter.LIKED -> liked
        LibFilter.DOWNLOADED -> offline
        null -> all.take(25)
        else -> emptyList()
    }.filter(::matches)
    val selectedSongs = all.filter { it.path in selectedPaths }

    Box(Modifier.fillMaxSize().background(LiquidColors.Base)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 96.dp)) {
            // ---- Title bar ----
            item {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ScreenTitle("Library", Modifier.weight(1f))
                    IconButton(onClick = { onOpenCollection("history", null) }) { Icon(Icons.Default.History, "History", tint = Color.White) }
                    IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                        Icon(if (searching) Icons.Default.SearchOff else Icons.Default.Search, "Search library", tint = Color.White)
                    }
                    Box {
                        IconButton(onClick = { showMore = true }) { Icon(Icons.Default.MoreVert, "More", tint = Color.White) }
                        DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                            DropdownMenuItem(
                                text = { Text("Import audio files") },
                                leadingIcon = { Icon(Icons.Default.FileOpen, null) },
                                onClick = { showMore = false; importLauncher.launch("audio/*") }
                            )
                            DropdownMenuItem(
                                text = { Text("Scan phone for music") },
                                leadingIcon = { Icon(Icons.Default.PhoneAndroid, null) },
                                onClick = { showMore = false; scanLauncher.launch(scanPermission) }
                            )
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                leadingIcon = { Icon(Icons.Default.Settings, null) },
                                onClick = { showMore = false; onOpenSettings() }
                            )
                        }
                    }
                }
            }
            // ---- Filter chips ----
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (filter != null) item {
                        PillChip("", selected = false, onClick = { filter = null }, icon = Icons.Default.Close, modifier = Modifier.animateItem())
                    }
                    items(LibFilter.entries.filter { filter == null || it == filter }, key = { it.name }) { f ->
                        PillChip(f.label, selected = filter == f, onClick = { filter = if (filter == f) null else f }, modifier = Modifier.animateItem())
                    }
                }
            }
            if (searching) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search your library", color = LiquidColors.Muted) },
                        leadingIcon = { Icon(Icons.Default.Search, null, tint = LiquidColors.Muted) },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        colors = liquidFieldColors(),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
            // ---- Sort row ----
            if (filter == LibFilter.SONGS || filter == LibFilter.LIKED || filter == LibFilter.DOWNLOADED) {
                item {
                    Box(Modifier.padding(horizontal = 8.dp)) {
                        TextButton(onClick = { showSort = true }) {
                            Text(sort.label, color = LiquidColors.Muted)
                            Icon(Icons.Default.KeyboardArrowDown, null, tint = LiquidColors.Muted)
                        }
                        DropdownMenu(expanded = showSort, onDismissRequest = { showSort = false }) {
                            LibrarySort.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s.label) },
                                    onClick = { sort = s; showSort = false },
                                    trailingIcon = { if (s == sort) Icon(Icons.Default.Check, null) }
                                )
                            }
                        }
                    }
                }
            }

            // ---- Downloads in progress ----
            if ((filter == null || filter == LibFilter.DOWNLOADED) && visibleDownloads.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Downloading", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1f))
                        TextButton(onClick = { Downloads.clearFinished(context) }) { Text("Clear finished", color = LiquidColors.Muted) }
                    }
                }
                items(visibleDownloads, key = { "dl-" + it.id }) { d ->
                    Box(Modifier.animateItem()) { DownloadRow(d) { Downloads.cancel(context, d.id) } }
                }
            }

            // ---- Auto playlists + playlists ----
            if (filter == null || filter == LibFilter.PLAYLISTS) {
                item(key = "new-playlist") {
                    ListRow(
                        "New playlist", "Name it, then add songs",
                        onClick = { AppState.createPlaylist() },
                        titleColor = Color.White,
                        art = {
                            Box(Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)).background(LiquidColors.Recessed), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Add, null, tint = Settings.accent, modifier = Modifier.size(30.dp))
                            }
                        }
                    )
                }
                item(key = "liked") {
                    ListRow(
                        "Liked songs", "Auto playlist • ${liked.size} songs",
                        onClick = { onOpenCollection("liked", null) },
                        art = { LikedArt(Modifier.size(56.dp).clip(RoundedCornerShape(4.dp))) }
                    )
                }
                item(key = "offline") {
                    ListRow(
                        "Downloaded", "Auto playlist • ${offline.size} songs",
                        onClick = { onOpenCollection("downloads", null) },
                        art = { DownloadedArt(Modifier.size(56.dp).clip(RoundedCornerShape(4.dp))) }
                    )
                }
                items(playlists.filter { query.isBlank() || it.name.contains(query, true) }, key = { "pl-" + it.id }) { pl ->
                    ListRow(
                        pl.name, "Playlist • ${pl.count} songs",
                        modifier = Modifier.animateItem(),
                        onClick = { onOpenCollection("playlist", pl.id.toString()) },
                        art = { PlaylistCover(pl, 56.dp, corner = 4.dp) }
                    )
                }
            }

            // ---- Artists ----
            if (filter == LibFilter.ARTISTS) {
                val artists = all.filter(::matches).groupBy { it.artist.ifBlank { "Unknown" } }.toList().sortedBy { it.first.lowercase() }
                if (artists.isEmpty() && loaded) item { EmptyText("No artists yet") }
                items(artists, key = { "ar-" + it.first }) { (name, list) ->
                    ListRow(
                        name, "Artist • ${list.size} songs",
                        modifier = Modifier.animateItem(),
                        onClick = { onOpenCollection("artist", name) },
                        art = { Cover(list.firstOrNull { !it.cover.isNullOrBlank() }?.cover, 56.dp, shape = CircleShape) }
                    )
                }
            }

            // ---- Songs ----
            if (filter != LibFilter.PLAYLISTS && filter != LibFilter.ARTISTS) {
                if (filter == null && songs.isNotEmpty()) {
                    item {
                        Text("Recently added", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp))
                    }
                } else if (songs.isNotEmpty()) {
                    item {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { AppState.playQueue(songs.map { it.toTrack() }) },
                                colors = ButtonDefaults.buttonColors(containerColor = Settings.accent, contentColor = LiquidColors.Base)
                            ) { Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Play") }
                            OutlinedButton(onClick = { AppState.playQueue(songs.map { it.toTrack() }, shuffled = true) }) {
                                Icon(Icons.Default.Shuffle, null, Modifier.size(18.dp), tint = Color.White); Spacer(Modifier.width(4.dp)); Text("Shuffle", color = Color.White)
                            }
                        }
                    }
                }
                if (songs.isEmpty() && loaded && filter != null) {
                    item {
                        EmptyText(
                            when {
                                query.isNotBlank() -> "No matches"
                                filter == LibFilter.LIKED -> "Tap ♥ on any song to like it"
                                filter == LibFilter.DOWNLOADED -> "Downloaded and imported songs show up here"
                                else -> "Your library is empty. Download from Search, import files, or scan your phone."
                            }
                        )
                    }
                }
                itemsIndexed(songs, key = { _, t -> "s-" + t.path }) { i, t ->
                    SongRow(
                        t.toTrack(),
                        modifier = Modifier.animateItem(),
                        subtitlePrefix = if (t.favorite && filter != LibFilter.LIKED) "♥" else null,
                        selected = if (selecting) t.path in selectedPaths else null,
                        onClick = {
                            if (selecting) toggleSelected(t.path)
                            else AppState.playQueue(songs.map { it.toTrack() }, i)
                        },
                        onLongClick = { haptics.confirm(); toggleSelected(t.path) },
                        onMenu = { AppState.openSheet(t.toTrack(), t) }
                    )
                }
            }
        }

        // Shrinks to just "+" while scrolling so it never hides content.
        val expanded by remember { derivedStateOf { listState.firstVisibleItemIndex < 2 } }
        if (!selecting) ExtendedFloatingActionButton(
            text = { Text("New playlist", style = MaterialTheme.typography.titleMedium) },
            icon = { Icon(Icons.Default.Add, null) },
            onClick = { AppState.createPlaylist() },
            expanded = expanded,
            containerColor = Settings.accent,
            contentColor = LiquidColors.Base,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        )

        // ---- Selection bars ----
        AnimatedVisibility(
            visible = selecting,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            val visiblePaths = songs.map { it.path }
            val allVisibleSelected = visiblePaths.isNotEmpty() && selectedPaths.containsAll(visiblePaths)
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(LiquidColors.Elevated)
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selectedPaths = emptySet() }) { Icon(Icons.Default.Close, "Cancel selection", tint = Color.White) }
                Text(
                    "${selectedPaths.size} selected",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(start = 4.dp)
                )
                TextButton(onClick = {
                    selectedPaths = if (allVisibleSelected) selectedPaths - visiblePaths.toSet() else selectedPaths + visiblePaths
                }) {
                    Text(if (allVisibleSelected) "Select none" else "Select all", color = Settings.accent)
                }
            }
        }
        AnimatedVisibility(
            visible = selecting,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val tracks = selectedSongs.map { it.toTrack() }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(LiquidColors.Elevated)
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                SelectionAction(Icons.Default.PlayArrow, "Play") {
                    AppState.playQueue(tracks)
                    selectedPaths = emptySet()
                }
                SelectionAction(Icons.Default.QueueMusic, "Queue") {
                    AppState.addAllToQueue(tracks)
                    selectedPaths = emptySet()
                }
                SelectionAction(Icons.Default.PlaylistAdd, "Playlist") {
                    AppState.addToPlaylist(tracks)
                    selectedPaths = emptySet()
                }
                SelectionAction(Icons.Default.Download, "Download") {
                    val n = Downloads.enqueueAll(context, tracks)
                    AppState.toast(if (n == 0) "Already downloaded" else "Downloading $n songs")
                    selectedPaths = emptySet()
                }
                SelectionAction(Icons.Default.Delete, "Remove", tint = LiquidColors.Danger) { confirmRemove = true }
            }
        }
    }

    if (confirmRemove && selectedSongs.isNotEmpty()) {
        val count = selectedSongs.size
        val hasFiles = selectedSongs.any { !it.path.startsWith("http") && !it.path.startsWith("content:") }
        val hasPhoneSongs = selectedSongs.any { it.path.startsWith("content:") }
        ConfirmDialog(
            title = if (count == 1) "Remove 1 song?" else "Remove $count songs?",
            text = buildString {
                append(if (count == 1) "It will be removed from your library and playlists." else "They will be removed from your library and playlists.")
                if (hasFiles) append(" Downloaded and imported files are deleted.")
                if (hasPhoneSongs) append(" Songs on your phone stay on your phone.")
            },
            confirmLabel = "Remove",
            onConfirm = {
                val toRemove = selectedSongs
                confirmRemove = false
                selectedPaths = emptySet()
                AppState.removeFromLibrary(context, toRemove)
            },
            onDismiss = { confirmRemove = false }
        )
    }
}

@Composable
private fun SelectionAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = tint)
        Spacer(Modifier.height(2.dp))
        Text(label, color = tint, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(text, color = LiquidColors.Muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp))
}

@Composable
private fun DownloadRow(d: DownloadItem, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)).background(LiquidColors.Recessed), contentAlignment = Alignment.Center) {
            when {
                d.state == WorkInfo.State.FAILED -> Icon(Icons.Default.ErrorOutline, null, tint = LiquidColors.Danger)
                d.state == WorkInfo.State.RUNNING && d.progress >= 0 ->
                    CircularProgressIndicator(progress = { d.progress / 100f }, color = Settings.accent, modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                else -> CircularProgressIndicator(color = LiquidColors.Muted, modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(d.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val status = when (d.state) {
                WorkInfo.State.RUNNING -> if (d.progress >= 0) "Downloading • ${d.progress}%" else "Downloading…"
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> if (Settings.wifiOnlyDownloads) "Waiting for Wi-Fi" else "Waiting…"
                WorkInfo.State.FAILED -> "Failed" + (d.error?.let { " • $it" } ?: "")
                else -> d.state.name.lowercase()
            }
            Text(status, color = if (d.state == WorkInfo.State.FAILED) LiquidColors.Danger else LiquidColors.Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
        if (d.isActive) IconButton(onClick = onCancel) { Icon(Icons.Default.Close, "Cancel", tint = LiquidColors.Muted) }
    }
}
