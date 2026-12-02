package com.liquidmusic.app.ui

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Mood chips on Home → the search used to fill that section. */
/**
 * Mood chips, labelled in Liquid's own vocabulary. Each chip is one short word
 * and a searchable query that reliably returns songs (not reaction videos,
 * tutorials, or long mixes) via YouTube Music's song-search filter.
 */
private val MOODS = listOf(
    "Still"  to "ambient chill",
    "Flow"   to "lofi beats",
    "Spark"  to "indie dance",
    "Depth"  to "instrumental focus",
    "Rush"   to "high energy workout",
    "Glow"   to "feel good hits",
    "Fever"  to "party anthems",
    "Warm"   to "slow jams",
    "Drift"  to "sleepy acoustic",
    "Rain"   to "sad indie"
)

/** Network results kept for the life of the process, so Home doesn't refetch on every visit. */
private object HomeFeed {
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

    var history by remember { mutableStateOf<List<Track>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var likedCount by remember { mutableIntStateOf(0) }
    var offlineCount by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(AppState.libraryVersion) {
        val h = withContext(Dispatchers.IO) { db.getHistory(30) }
        val pls = withContext(Dispatchers.IO) { db.getPlaylists() }
        val all = withContext(Dispatchers.IO) { db.getTracks() }
        history = h
        playlists = pls
        likedCount = all.count { it.favorite }
        offlineCount = all.count { !it.path.startsWith("http") }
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

    // Mood chip
    var mood by rememberSaveable { mutableStateOf<String?>(null) }
    var moodTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var moodLoading by remember { mutableStateOf(false) }
    var moodError by remember { mutableStateOf<String?>(null) }
    var moodRetryKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(mood, moodRetryKey) {
        val m = mood ?: return@LaunchedEffect
        HomeFeed.moods[m]?.let { moodTracks = it; moodError = null; return@LaunchedEffect }
        moodLoading = true
        moodTracks = emptyList()
        moodError = null
        try {
            val q = MOODS.first { it.first == m }.second
            // Use YouTube Music's song search where available — gives real
            // songs rather than mix compilations or long DJ sets.
            val found = Extractor.search(q, SearchFilter.SONGS).tracks.ifEmpty { Extractor.search(q) }
            if (found.isEmpty()) {
                moodError = "No results for $m right now"
            } else {
                moodTracks = found
                HomeFeed.moods[m] = found
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            moodError = "Couldn't load $m — check your connection"
        } finally {
            moodLoading = false
        }
    }

    val accent = AppState.accentColor
    Box(Modifier.fillMaxSize().background(LiquidColors.Base)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidMark(28.dp, accent)
                    Spacer(Modifier.width(10.dp))
                    Text("liquid", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = LiquidColors.OnPrimaryText, letterSpacing = (-1.2).sp)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onOpenSearch) { Icon(Icons.Default.Search, "Search", tint = Color.White) }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "Settings", tint = Color.White) }
                }
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(MOODS) { (label, _) ->
                        PillChip(label, selected = mood == label, onClick = { mood = if (mood == label) null else label })
                    }
                }
            }

            // ---- Selected mood ----
            val activeMood = mood
            if (activeMood != null) {
                item { HomeSection(activeMood, caption = "Mood") }
                item {
                    when {
                        moodLoading -> Column { repeat(4) { SkeletonRow() } }
                        moodError != null -> MoodError(moodError!!, onRetry = { moodRetryKey++ })
                        moodTracks.isNotEmpty() -> QuickPicksGrid(moodTracks)
                        else -> Text(
                            "Nothing to show here",
                            color = LiquidColors.Muted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                }
            }

            // ---- Welcome (first run) ----
            if (loaded && history.isEmpty() && playlists.isEmpty() && likedCount == 0 && offlineCount == 0) {
                item { WelcomeCard(onOpenSearch) }
            }

            // ---- Listen again ----
            if (history.isNotEmpty()) {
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
                        itemsIndexed(tiles) { i, t -> GridTile(t, 148.dp) { AppState.playQueue(tiles, i) } }
                    }
                }
            }

            // ---- Quick picks ----
            if (seed != null && !(quickPicksFailed && quickPicks.isEmpty())) {
                item(key = "qp-title") { HomeSection("Keep going", caption = "Like what you played last", modifier = Modifier.animateItem()) }
                item(key = "qp") {
                    Box(Modifier.animateItem()) {
                        if (quickPicks.isEmpty()) Column { repeat(4) { SkeletonRow() } } else QuickPicksGrid(quickPicks)
                    }
                }
            }

            // ---- Your library ----
            if (likedCount > 0 || offlineCount > 0 || playlists.isNotEmpty()) {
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
            if (history.size >= 6) {
                item { HomeSection("Your favourites", caption = "Most played") }
                item {
                    var top by remember { mutableStateOf<List<Track>>(emptyList()) }
                    LaunchedEffect(AppState.libraryVersion) { top = withContext(Dispatchers.IO) { db.getHistory(12, mostPlayed = true) } }
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(top.size) { i ->
                            val t = top[i]
                            MediaCard(t.title, t.artist, onClick = { AppState.playQueue(top, i) }, width = 140.dp) { m -> CoverFill(t.thumbnail, m) }
                        }
                    }
                }
            }
        }
    }
}

/** Paged grid of 4 compact rows per column, like a streaming app's "Quick picks". */
@Composable
private fun QuickPicksGrid(tracks: List<Track>) {
    val rows = minOf(4, tracks.size)
    LazyHorizontalGrid(
        rows = GridCells.Fixed(rows),
        modifier = Modifier.height((rows * 64).dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(tracks) { i, t ->
            QuickPickRow(t, onClick = { AppState.playQueue(tracks, i) }, modifier = Modifier.width(310.dp))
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
        Text("Welcome to Liquid", style = MaterialTheme.typography.titleLarge, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            "Search for a song or artist, paste a YouTube playlist link, or import your own music. Your home feed fills up as you listen.",
            color = LiquidColors.Muted
        )
        Spacer(Modifier.height(14.dp))
        Button(onClick = onOpenSearch, colors = ButtonDefaults.buttonColors(containerColor = AppState.accentColor, contentColor = LiquidColors.Base)) {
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
