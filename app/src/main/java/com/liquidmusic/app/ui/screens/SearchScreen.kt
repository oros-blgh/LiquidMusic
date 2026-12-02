package com.liquidmusic.app.ui.screens

import com.liquidmusic.app.ui.components.*
import com.liquidmusic.app.ui.sheets.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val RECENT_SEP = "\u0001"

/** The last search and its results, so switching tabs and back keeps them on screen. */
private object SearchCache {
    var query = ""
    var filter = SearchFilter.ALL
    var tracks: List<Track> = emptyList()
    var playlists: List<PlaylistRef> = emptyList()
    var artists: List<ArtistRef> = emptyList()
    var link: LinkResult? = null
    var linkUrl: String? = null

    fun save(q: String, f: SearchFilter, t: List<Track>, p: List<PlaylistRef>, a: List<ArtistRef>, l: LinkResult?, url: String?) {
        query = q; filter = f; tracks = t; playlists = p; artists = a; link = l; linkUrl = url
    }
}

@Composable
fun SearchScreen(onOpenCollection: (kind: String, id: String?) -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val prefs = remember { Settings.prefs(context) }
    val db = remember { MusicDb.get(context) }

    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(SearchCache.query)) }
    val query = field.text
    var filter by rememberSaveable { mutableStateOf(SearchCache.filter) }
    var tracks by remember { mutableStateOf(SearchCache.tracks) }
    var playlists by remember { mutableStateOf(SearchCache.playlists) }
    var artists by remember { mutableStateOf(SearchCache.artists) }
    var link by remember { mutableStateOf(SearchCache.link) }
    var linkUrl by remember { mutableStateOf(SearchCache.linkUrl) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var recent by remember {
        mutableStateOf(prefs.getString(AppState.Key.RECENT_SEARCHES, "").orEmpty().split(RECENT_SEP).filter { it.isNotBlank() })
    }
    fun rememberSearch(text: String = field.text) {
        val q = text.trim()
        if (q.length < 2 || Extractor.isLink(q)) return
        recent = (listOf(q) + recent.filter { !it.equals(q, ignoreCase = true) }).take(12)
        prefs.edit().putString(AppState.Key.RECENT_SEARCHES, recent.joinToString(RECENT_SEP)).apply()
    }
    fun removeRecent(term: String) {
        recent = recent - term
        prefs.edit().putString(AppState.Key.RECENT_SEARCHES, recent.joinToString(RECENT_SEP)).apply()
    }
    fun setQuery(text: String) {
        field = TextFieldValue(text, TextRange(text.length))
    }

    var recentlyPlayed by remember { mutableStateOf<List<Track>>(emptyList()) }
    LaunchedEffect(AppState.libraryVersion) { recentlyPlayed = withContext(Dispatchers.IO) { db.getHistory(12) } }

    // Shared links and "Go to artist" land here.
    LaunchedEffect(AppState.pendingQuery) {
        AppState.pendingQuery?.let {
            setQuery(it)
            AppState.pendingQuery = null
            focus.clearFocus()
        }
    }

    LaunchedEffect(query, filter) {
        val q = query.trim()
        error = null
        if (q.length < 2) {
            tracks = emptyList()
            playlists = emptyList()
            artists = emptyList()
            link = null
            linkUrl = null
            SearchCache.save("", filter, emptyList(), emptyList(), emptyList(), null, null)
            return@LaunchedEffect
        }
        // Coming back to the tab: the results on screen are already for this query.
        if (q == SearchCache.query.trim() && filter == SearchCache.filter && (tracks.isNotEmpty() || playlists.isNotEmpty() || artists.isNotEmpty())) {
            return@LaunchedEffect
        }
        val isLink = Extractor.isLink(q)
        if (!isLink) delay(400) // wait for the user to stop typing
        loading = true
        try {
            if (isLink) {
                val url = Extractor.extractUrl(q) ?: q
                link = Extractor.resolveLink(url)
                linkUrl = url
                tracks = link?.tracks.orEmpty()
                playlists = emptyList()
                artists = emptyList()
            } else {
                link = null
                linkUrl = null
                val r = Extractor.search(q, filter)
                tracks = r.tracks
                playlists = r.playlists
                artists = r.artists
            }
            if (tracks.isEmpty() && playlists.isEmpty() && artists.isEmpty()) error = "No results for “$q”"
            SearchCache.save(q, filter, tracks, playlists, artists, link, linkUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            tracks = emptyList(); playlists = emptyList(); artists = emptyList()
            error = if (isLink) "Couldn't open that link" else "Search failed — check your connection"
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().background(LiquidColors.Base)) {
        // ---- Search pill ----
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = field,
                onValueChange = { field = it },
                placeholder = { Text("Search songs, artists, links", color = LiquidColors.Muted) },
                leadingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { setQuery(""); focus.clearFocus() }) {
                            Icon(Icons.Default.ArrowBack, "Back", tint = Color.White)
                        }
                    } else {
                        Icon(Icons.Default.Search, null, tint = LiquidColors.Muted)
                    }
                },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { setQuery(""); focusRequester.requestFocus() }) {
                        Icon(Icons.Default.Close, "Clear", tint = Color.White)
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { rememberSearch(); focus.clearFocus() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = LiquidColors.Chip,
                    unfocusedContainerColor = LiquidColors.Chip,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Settings.accent
                ),
                modifier = Modifier.weight(1f).focusRequester(focusRequester)
            )
        }

        if (query.trim().length < 2) {
            RecentPanel(
                recentlyPlayed = recentlyPlayed,
                recent = recent,
                onPick = { setQuery(it); rememberSearch(it); focus.clearFocus() },
                onFill = { setQuery("$it "); focusRequester.requestFocus() },
                onRemove = ::removeRecent,
                onClearAll = {
                    recent = emptyList()
                    prefs.edit().remove(AppState.Key.RECENT_SEARCHES).apply()
                }
            )
            return@Column
        }

        // ---- Filters ----
        if (!Extractor.isLink(query.trim())) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(SearchFilter.entries) { f ->
                    PillChip(f.label, selected = filter == f, onClick = { filter = f })
                }
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = Settings.accent, trackColor = Color.Transparent)
        error?.let { Text(it, color = LiquidColors.Muted, modifier = Modifier.padding(16.dp)) }

        if (loading && tracks.isEmpty() && playlists.isEmpty() && artists.isEmpty()) {
            SkeletonList(8)
            return@Column
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
            val l = link
            if (l != null && l.isPlaylist && linkUrl != null) {
                item {
                    PlaylistRow(
                        title = l.title ?: "Playlist",
                        subtitle = listOf("Playlist", l.uploader, "${l.tracks.size} songs").filter { it.isNotBlank() }.joinToString(" • "),
                        thumbnail = l.thumbnail,
                        onClick = { onOpenCollection("yt", linkUrl) }
                    )
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = LiquidColors.SoftBorder)
                }
            }
            items(artists.distinctBy { it.url }, key = { "a:" + it.url }) { a ->
                ListRow(
                    modifier = Modifier.animateItem(),
                    title = a.name,
                    subtitle = listOf("Artist", subscriberLabel(a.subscribers)).filter { it.isNotBlank() }.joinToString(" • "),
                    onClick = { rememberSearch(); onOpenCollection("ytartist", a.name) },
                    art = { Cover(a.thumbnail, 56.dp, shape = CircleShape) },
                    trailing = { Icon(Icons.Default.ChevronRight, null, tint = LiquidColors.Muted, modifier = Modifier.padding(end = 12.dp)) }
                )
            }
            items(playlists.distinctBy { it.url }, key = { "p:" + it.url }) { p ->
                PlaylistRow(
                    modifier = Modifier.animateItem(),
                    title = p.title,
                    subtitle = listOf("Playlist", p.uploader, if (p.count > 0) "${p.count} songs" else "").filter { it.isNotBlank() }.joinToString(" • "),
                    thumbnail = p.thumbnail,
                    onClick = { rememberSearch(); onOpenCollection("yt", p.url) }
                )
            }
            itemsIndexed(tracks.distinctBy { it.url }, key = { _, t -> "t:" + t.url }) { _, t ->
                SongRow(
                    t,
                    modifier = Modifier.animateItem(),
                    subtitlePrefix = if (filter == SearchFilter.SONGS) "Song" else null,
                    onClick = {
                        rememberSearch()
                        val i = tracks.indexOf(t)
                        if (l?.isPlaylist == true) AppState.playQueue(tracks, i) else AppState.playSong(tracks, i)
                    }
                )
            }
        }
    }
}

/** "248M subscribers" style label; empty when YouTube doesn't say. */
private fun subscriberLabel(count: Long): String = when {
    count >= 1_000_000_000 -> String.format(java.util.Locale.US, "%.1fB subscribers", count / 1e9).replace(".0B", "B")
    count >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM subscribers", count / 1e6).replace(".0M", "M")
    count >= 1_000 -> String.format(java.util.Locale.US, "%.1fK subscribers", count / 1e3).replace(".0K", "K")
    count > 0 -> "$count subscribers"
    else -> ""
}

@Composable
private fun PlaylistRow(title: String, subtitle: String, thumbnail: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ListRow(
        modifier = modifier,
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        art = { Cover(thumbnail, 56.dp, corner = 4.dp) },
        trailing = { Icon(Icons.Default.ChevronRight, null, tint = LiquidColors.Muted, modifier = Modifier.padding(end = 12.dp)) }
    )
}

@Composable
private fun ColumnScope.RecentPanel(
    recentlyPlayed: List<Track>,
    recent: List<String>,
    onPick: (String) -> Unit,
    onFill: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit
) {
    if (recentlyPlayed.isEmpty() && recent.isEmpty()) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                Icon(Icons.Default.Search, null, tint = LiquidColors.Muted, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(12.dp))
                Text("Find songs, artists and playlists", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("You can also paste a YouTube video or playlist link", color = LiquidColors.Muted)
            }
        }
        return
    }
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (recentlyPlayed.isNotEmpty()) {
            item {
                Text("Recently played", color = LiquidColors.Muted, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp))
            }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recentlyPlayed.size) { i ->
                        val t = recentlyPlayed[i]
                        Column(Modifier.width(110.dp).clickable { AppState.playSong(recentlyPlayed, i) }) {
                            Cover(t.thumbnail, 110.dp, corner = 6.dp)
                            Spacer(Modifier.height(6.dp))
                            Text(t.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (recent.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent searches", color = LiquidColors.Muted, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearAll) { Text("Clear all", color = LiquidColors.Muted) }
                }
            }
            items(recent, key = { it }) { term ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(term) }.padding(start = 20.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.History, null, tint = Color.White, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(24.dp))
                    Text(term, color = Color.White, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onRemove(term) }) { Icon(Icons.Default.Close, "Remove", tint = LiquidColors.Muted, modifier = Modifier.size(20.dp)) }
                    IconButton(onClick = { onFill(term) }) { Icon(Icons.Default.NorthWest, "Edit search", tint = Color.White) }
                }
            }
        }
    }
}
