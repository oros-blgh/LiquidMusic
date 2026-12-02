package com.liquidmusic.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.components.*
import com.liquidmusic.app.ui.sheets.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Full-screen multi-select of your library + recently played songs. */
@Composable
fun SongPickerScreen(playlistId: Long, onDone: () -> Unit, onSearchOnline: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { MusicDb.get(context) }
    var playlistName by remember { mutableStateOf("") }
    var songs by remember { mutableStateOf<List<Track>?>(null) }
    var already by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selected = remember { mutableStateListOf<String>() }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(playlistId) {
        val (name, all, inList) = withContext(Dispatchers.IO) {
            Triple(
                db.getPlaylists().firstOrNull { it.id == playlistId }?.name ?: "Playlist",
                db.pickableSongs(),
                db.getPlaylistTracks(playlistId).flatMap { listOfNotNull(it.url, it.localPath) }.toSet()
            )
        }
        playlistName = name; songs = all; already = inList
    }

    // Rows are keyed by address, so each may appear only once.
    val filtered = songs.orEmpty().distinctBy { it.url }.filter {
        query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true)
    }

    Box(Modifier.fillMaxSize().background(LiquidColors.Base)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDone) { Icon(Icons.Default.Close, "Close", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text("Add songs", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text("to $playlistName", color = LiquidColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Find in your songs", color = LiquidColors.Muted) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = LiquidColors.Muted) },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = liquidFieldColors(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            )
            val list = songs
            when {
                list == null -> SkeletonList()
                list.isEmpty() -> Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No songs to pick from yet", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text("Play or download some songs first, or find one online and use ⋮ → Save to playlist.", color = LiquidColors.Muted)
                    Spacer(Modifier.height(16.dp))
                    ActionPill(Icons.Default.Search, "Search online", onClick = onSearchOnline, primary = true)
                }
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 120.dp)) {
                    item {
                        Text(
                            "Your songs and recently played",
                            color = LiquidColors.Muted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    items(filtered, key = { it.url }) { t ->
                        val inPlaylist = t.url in already || (t.localPath != null && t.localPath in already)
                        val checked = inPlaylist || t.url in selected
                        ListRow(
                            title = t.title,
                            subtitle = if (inPlaylist) "Already in playlist" else trackSubtitle(t),
                            onClick = {
                                if (!inPlaylist) { if (t.url in selected) selected.remove(t.url) else selected.add(t.url) }
                            },
                            modifier = Modifier.animateItem(),
                            art = { Cover(t.thumbnail, 52.dp, corner = 4.dp) },
                            trailing = {
                                Checkbox(
                                    checked = checked,
                                    enabled = !inPlaylist,
                                    onCheckedChange = { on -> if (on) selected.add(t.url) else selected.remove(t.url) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = Settings.accent,
                                        checkmarkColor = Color.Black,
                                        uncheckedColor = LiquidColors.Muted
                                    )
                                )
                            }
                        )
                    }
                }
            }
        }

        // Floating confirm button slides in once something is selected.
        AnimatedVisibility(
            visible = selected.isNotEmpty(),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp)
        ) {
            ActionPill(
                Icons.Default.PlaylistAdd,
                "Add ${selected.size} ${if (selected.size == 1) "song" else "songs"}",
                primary = true,
                modifier = Modifier.animateContentSize(),
                onClick = {
                    val chosen = selected.toList()
                    val byUrl = songs.orEmpty().associateBy { it.url }
                    scope.launch {
                        withContext(Dispatchers.IO) { db.addAllToPlaylist(playlistId, chosen.mapNotNull { byUrl[it] }) }
                        AppState.onLibraryChanged(context)
                        AppState.toast("Added ${chosen.size} ${if (chosen.size == 1) "song" else "songs"} to “$playlistName”")
                        onDone()
                    }
                }
            )
        }
    }
}
