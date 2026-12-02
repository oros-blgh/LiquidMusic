package com.liquidmusic.app.ui.screens

import com.liquidmusic.app.ui.components.*
import com.liquidmusic.app.ui.sheets.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Network results kept for the life of the process, so Home doesn't refetch on every visit. */
/**
 * What Home last showed, kept for the life of the app process. Coming back to
 * the tab draws this instantly instead of an empty screen, then refreshes.
 */
private object HomeFeed {
    var loaded = false
    var history: List<Track> = emptyList()
    var mostPlayed: List<Track> = emptyList()
    var playlists: List<Playlist> = emptyList()
    var likedCount = 0
    var offlineCount = 0
    var quickPicksSeed: String? = null
    var quickPicks: List<Track> = emptyList()
    val moods = HashMap<String, List<Track>>()
}

@Composable
fun HomeScreen(
    onOpenCollection: (kind: String, id: String?) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { MusicDb.get(context) }

    var history by remember { mutableStateOf(HomeFeed.history) }
    var mostPlayed by remember { mutableStateOf(HomeFeed.mostPlayed) }
    var playlists by remember { mutableStateOf(HomeFeed.playlists) }
    var likedCount by remember { mutableIntStateOf(HomeFeed.likedCount) }
    var offlineCount by remember { mutableIntStateOf(HomeFeed.offlineCount) }
    var loaded by remember { mutableStateOf(HomeFeed.loaded) }

    LaunchedEffect(AppState.libraryVersion) {
        withContext(Dispatchers.IO) {
            val all = db.getTracks()
            HomeFeed.history = db.getHistory(30)
            HomeFeed.mostPlayed = db.getHistory(12, mostPlayed = true)
            HomeFeed.playlists = db.getPlaylists()
            HomeFeed.likedCount = all.count { it.favorite }
            HomeFeed.offlineCount = all.count { !it.path.startsWith("http") }
            HomeFeed.loaded = true
        }
        history = HomeFeed.history
        mostPlayed = HomeFeed.mostPlayed
        playlists = HomeFeed.playlists
        likedCount = HomeFeed.likedCount
        offlineCount = HomeFeed.offlineCount
        loaded = true
    }

    // Quick picks: songs related to what was played last.
    var quickPicks by remember { mutableStateOf(HomeFeed.quickPicks) }
    var quickPicksFailed by remember { mutableStateOf(false) }
    val seed = history.firstOrNull { it.url.startsWith("http") }
    LaunchedEffect(seed?.url) {
        val s = seed ?: return@LaunchedEffect
        if (HomeFeed.quickPicksSeed == s.url && HomeFeed.quickPicks.isNotEmpty()) {
            quickPicks = HomeFeed.quickPicks
            return@LaunchedEffect
        }
        try {
            val related = Extractor.getRelated(s.url, s.artist, s.title)
            if (related.isNotEmpty()) {
                HomeFeed.quickPicksSeed = s.url
                HomeFeed.quickPicks = related
                quickPicks = related
            }
            else quickPicksFailed = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            quickPicksFailed = true
        }
    }

    // Mood chip. The saved value is the mood's name; it may have been edited or removed since.
    var mood by rememberSaveable { mutableStateOf<String?>(null) }
    val visibleMoods = Moods.list.filter { it.visible }
    val active = visibleMoods.firstOrNull { it.name == mood }
    var moodTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var moodLoading by remember { mutableStateOf(false) }
    var moodError by remember { mutableStateOf<String?>(null) }
    var moodRetryKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(active?.search, moodRetryKey) {
        val m = active ?: return@LaunchedEffect
        moodError = null
        HomeFeed.moods[m.search]?.let { moodTracks = it; moodLoading = false; return@LaunchedEffect }
        moodLoading = true
        moodTracks = emptyList()
        try {
            val found = Extractor.moodTracks(m.search)
            if (found.isEmpty()) {
                moodError = "No songs found for ${m.name}"
            } else {
                moodTracks = found
                HomeFeed.moods[m.search] = found
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            moodError = "Couldn't load ${m.name}. Check your connection."
        }
        moodLoading = false
    }

    val accent = Settings.accent
    Box(Modifier.fillMaxSize().background(LiquidColors.Base)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidWordmark()
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onOpenSearch) { Icon(Icons.Default.Search, "Search", tint = Color.White) }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "Settings", tint = Color.White) }
                }
            }
            if (Settings.showMoods && visibleMoods.isNotEmpty()) item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleMoods) { m ->
                        PillChip(m.name, selected = mood == m.name, onClick = { mood = if (mood == m.name) null else m.name })
                    }
                }
            }

            // ---- Selected mood ----
            if (active != null && Settings.showMoods) {
                item { HomeSection(active.name, caption = "Mood") }
                if (!moodLoading && moodTracks.isNotEmpty()) item {
                    Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionPill(Icons.Default.PlayArrow, "Play", primary = true, onClick = { AppState.playQueue(moodTracks) })
                        ActionPill(
                            Icons.Default.Refresh, "New mix",
                            onClick = { HomeFeed.moods.remove(active.search); moodRetryKey++ },
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                }
                item {
                    when {
                        moodLoading -> Column { repeat(4) { SkeletonRow() } }
                        moodError != null -> MoodError(moodError!!, onRetry = { moodRetryKey++ })
                        // A mood is a station: start at the tapped song and carry on from there.
                        else -> QuickPicksGrid(moodTracks) { i -> AppState.playQueue(moodTracks.drop(i) + moodTracks.take(i)) }
                    }
                }
            }

            // ---- Welcome (first run) ----
            if (loaded && history.isEmpty() && playlists.isEmpty() && likedCount == 0 && offlineCount == 0) {
                item { WelcomeCard(onOpenSearch) }
            }

            // ---- Listen again ----
            if (Prefs.homeRecent.value && history.isNotEmpty()) {
                item { HomeSection("Dive back in", onMore = { onOpenCollection("history", null) }) }
                item {
                    val tiles = history.take(18)
                    LazyHorizontalGrid(
                        rows = GridCells.Fixed(if (tiles.size > 3) 2 else 1),
                        modifier = Modifier.height(if (tiles.size > 3) 148.dp * 2 + 8.dp else 148.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(tiles) { i, t -> GridTile(t, 148.dp) { AppState.playSong(tiles, i) } }
                    }
                }
            }

            // ---- Quick picks ----
            if (Prefs.homeQuick.value && seed != null && !(quickPicksFailed && quickPicks.isEmpty())) {
                item(key = "qp-title") { HomeSection("Keep going", caption = "Like what you played last", modifier = Modifier.animateItem()) }
                item(key = "qp") {
                    Box(Modifier.animateItem()) {
                        if (quickPicks.isEmpty()) Column { repeat(4) { SkeletonRow() } }
                        else QuickPicksGrid(quickPicks) { i -> AppState.playSong(quickPicks, i) }
                    }
                }
            }

            // ---- Your library ----
            if (Prefs.homeLibrary.value && (likedCount > 0 || offlineCount > 0 || playlists.isNotEmpty())) {
                item { HomeSection("Your library", onMore = { onOpenCollection("library", null) }) }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (offlineCount > 0) item {
                            MediaCard("Downloaded", "Auto playlist • $offlineCount songs", onClick = { onOpenCollection("downloads", null) }) { m ->
                                DownloadedArt(m)
                            }
                        }
                        if (likedCount > 0) item {
                            MediaCard("Liked songs", "Auto playlist • $likedCount songs", onClick = { onOpenCollection("liked", null) }) { m ->
                                LikedArt(m)
                            }
                        }
                        items(playlists, key = { it.id }) { pl ->
                            MediaCard(pl.name, "Playlist • ${pl.count} songs", onClick = { onOpenCollection("playlist", pl.id.toString()) }) { m ->
                                PlaylistCoverFill(pl, m, shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                            }
                        }
                    }
                }
            }

            // ---- Most played ----
            if (Prefs.homeFavourites.value && history.size >= 6 && mostPlayed.isNotEmpty()) {
                item { HomeSection("Your favourites", caption = "Most played") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(mostPlayed.size) { i ->
                            val t = mostPlayed[i]
                            MediaCard(t.title, t.artist, onClick = { AppState.playSong(mostPlayed, i) }, width = 140.dp) { m -> CoverFill(t.thumbnail, m) }
                        }
                    }
                }
            }
        }
    }
}

/** Paged grid of 4 compact rows per column, like a streaming app's "Quick picks". */
@Composable
private fun QuickPicksGrid(tracks: List<Track>, onPlay: (Int) -> Unit) {
    val rows = minOf(4, tracks.size)
    LazyHorizontalGrid(
        rows = GridCells.Fixed(rows),
        modifier = Modifier.height((rows * 64).dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(tracks) { i, t ->
            QuickPickRow(t, onClick = { onPlay(i) }, modifier = Modifier.width(310.dp))
        }
    }
}

@Composable
private fun WelcomeCard(onOpenSearch: () -> Unit) {
    Column(
        Modifier
            .padding(16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(LiquidColors.Elevated)
            .padding(20.dp)
    ) {
        Text("Welcome to Liquid Music", style = MaterialTheme.typography.titleLarge, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            "Search for a song or artist, paste a YouTube playlist link, or import your own music. Your home feed fills up as you listen.",
            color = LiquidColors.Muted
        )
        Spacer(Modifier.height(14.dp))
        Button(onClick = onOpenSearch, colors = ButtonDefaults.buttonColors(containerColor = Settings.accent, contentColor = LiquidColors.Base)) {
            Icon(Icons.Default.Search, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Start searching")
        }
    }
}

/**
 * Inline card shown when a mood load failed. Explains what happened and offers
 * a single clear action rather than a snackbar — the slot is already there so
 * a card is less disruptive and more findable.
 */
@Composable
private fun MoodError(message: String, onRetry: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(LiquidColors.Elevated)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(message, color = LiquidColors.OnPrimaryText)
            Text("YouTube can be flaky — try again in a second.", color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        ActionPill(Icons.Default.Refresh, "Retry", onClick = onRetry)
    }
}
