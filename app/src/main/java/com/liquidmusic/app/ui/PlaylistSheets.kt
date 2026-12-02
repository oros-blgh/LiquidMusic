package com.liquidmusic.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ------------------------------------------------------------------
// New playlist
// ------------------------------------------------------------------

/**
 * Step 1 of making a playlist: name it. Songs passed in (from a song's menu or
 * the queue) are added right away; otherwise the new playlist opens with an
 * "Add songs" button. [onCreated] receives the new playlist's id.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePlaylistSheet(songs: List<Track>, onDismiss: () -> Unit, onCreated: (Long, String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(250)
        runCatching { focus.requestFocus() }
    }

    fun create() {
        val n = name.trim()
        if (n.isEmpty() || busy) return
        busy = true
        scope.launch {
            val db = MusicDb.get(context)
            val id = withContext(Dispatchers.IO) {
                db.createPlaylist(n).also { if (it >= 0 && songs.isNotEmpty()) db.addAllToPlaylist(it, songs) }
            }
            busy = false
            if (id < 0) {
                error = "You already have a playlist called “$n”"
            } else {
                AppState.onLibraryChanged(context)
                onCreated(id, n)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiquidColors.Elevated,
        dragHandle = { BottomSheetDefaults.DragHandle(color = LiquidColors.Muted) }
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp).imePadding()) {
            Text("New playlist", style = MaterialTheme.typography.titleLarge, color = Color.White)
            Spacer(Modifier.height(4.dp))
            Text(
                if (songs.isEmpty()) "Give it a name — you'll add songs next."
                else "${songs.size} ${if (songs.size == 1) "song" else "songs"} will be added.",
                color = LiquidColors.Muted
            )
            if (songs.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row {
                    songs.take(5).forEachIndexed { i, t ->
                        Cover(
                            t.thumbnail, 44.dp,
                            modifier = Modifier
                                .offset(x = (-10 * i).dp)
                                .border(2.dp, LiquidColors.Elevated, RoundedCornerShape(6.dp))
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; error = null },
                placeholder = { Text("Playlist name", color = LiquidColors.Muted) },
                singleLine = true,
                isError = error != null,
                shape = RoundedCornerShape(12.dp),
                colors = liquidFieldColors(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { create() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
            AnimatedVisibility(visible = error != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Text(error.orEmpty(), color = LiquidColors.Danger, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("Cancel", color = Color.White) }
                Spacer(Modifier.width(8.dp))
                ActionPill(Icons.Default.Check, "Create", onClick = ::create, primary = true, enabled = name.isNotBlank() && !busy)
            }
        }
    }
}

// ------------------------------------------------------------------
// Save to playlist
// ------------------------------------------------------------------

/** Pick which playlist to save songs to. Playlists that already have the song show a check. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(songs: List<Track>, onDismiss: () -> Unit, onNewPlaylist: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { MusicDb.get(context) }
    var playlists by remember { mutableStateOf<List<Playlist>?>(null) }
    var containing by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var justAdded by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(Unit) {
        val (pls, contains) = withContext(Dispatchers.IO) {
            val p = db.getPlaylists()
            p to (if (songs.size == 1) db.playlistsContaining(songs.first()) else emptySet())
        }
        playlists = pls; containing = contains
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiquidColors.Elevated,
        dragHandle = { BottomSheetDefaults.DragHandle(color = LiquidColors.Muted) }
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text("Save to playlist", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Text(
                    if (songs.size == 1) songs.first().title else "${songs.size} songs",
                    color = LiquidColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(12.dp))

            // "New playlist" is always the first, most obvious option.
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onNewPlaylist).padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(Color.White),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(28.dp)) }
                Spacer(Modifier.width(16.dp))
                Text("New playlist", color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
            }

            val list = playlists
            when {
                list == null -> repeat(3) { SkeletonRow() }
                list.isEmpty() -> Text(
                    "You don't have any playlists yet.",
                    color = LiquidColors.Muted,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                )
                else -> LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(list, key = { it.id }) { pl ->
                        val has = pl.id in containing
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (has) {
                                        AppState.toast("Already in “${pl.name}”")
                                        return@clickable
                                    }
                                    scope.launch {
                                        withContext(Dispatchers.IO) { db.addAllToPlaylist(pl.id, songs) }
                                        containing = containing + pl.id
                                        justAdded = pl.id
                                        AppState.onLibraryChanged(context)
                                        AppState.toast("Saved to “${pl.name}”")
                                        delay(450) // let the check animation play
                                        onDismiss()
                                    }
                                }
                                .padding(horizontal = 24.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlaylistCover(pl, 52.dp, corner = 8.dp)
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(pl.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                                Text("${pl.count + if (justAdded == pl.id) songs.size else 0} songs", color = LiquidColors.Muted)
                            }
                            AnimatedVisibility(visible = has, enter = scaleIn() + fadeIn()) {
                                Box(
                                    Modifier.size(28.dp).clip(CircleShape).background(AppState.accentColor),
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Default.Check, "Saved here", tint = Color.Black, modifier = Modifier.size(18.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------
// Song picker (step 2: add songs to a playlist)
// ------------------------------------------------------------------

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

    val filtered = songs.orEmpty().filter {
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
                                        checkedColor = AppState.accentColor,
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
