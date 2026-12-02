package com.liquidmusic.app.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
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
import com.liquidmusic.app.ui.components.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
                                    Modifier.size(28.dp).clip(CircleShape).background(Settings.accent),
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
