package com.liquidmusic.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.components.*
import com.liquidmusic.app.ui.sheets.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/* The three panels of the player's bottom sheet: Up next, Lyrics and Related. */

/** The "Up next" list shown in the player's sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QueueList() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { MusicDb.get(context) }
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (AppState.currentIndex > 1) listState.scrollToItem(AppState.currentIndex)
    }

    fun offerUndo(message: String, undo: () -> Unit) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) undo()
        }
    }

    fun removed(songs: List<Pair<Int, Track>>) {
        if (songs.isNotEmpty()) {
            offerUndo("Removed ${songs.size} " + if (songs.size == 1) "song" else "songs") { AppState.restore(songs) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val size = AppState.queue.size
            val upcoming = (size - AppState.playPosition).coerceAtLeast(0)
            val played = (AppState.playPosition - 1).coerceAtLeast(0)
            val duplicates = size - AppState.queue.distinctBy { it.url }.size

            Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp)) {
                Text("Playing from your queue", color = Color.White, style = MaterialTheme.typography.titleSmall)
                val totalSec = AppState.queue.sumOf { it.duration.toLong() }
                Text(
                    "$size songs, $upcoming still to come" + if (totalSec > 0) " (${formatTime(totalSec * 1000L)} in all)" else "",
                    color = LiquidColors.Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (size > 0) {
                // Wraps instead of scrolling sideways, so none of the actions hide off-screen.
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ActionPill(Icons.Default.PlaylistRemove, "Clear upcoming", enabled = upcoming > 0, onClick = { AppState.clearUpcoming(::removed) })
                    ActionPill(Icons.Default.History, "Clear played", enabled = played > 0, onClick = { AppState.clearPlayed(::removed) })
                    if (duplicates > 0) ActionPill(Icons.Default.ContentCopy, "Remove repeats", onClick = { AppState.removeDuplicates(::removed) })
                    ActionPill(Icons.Default.DeleteSweep, "Clear all", onClick = { confirmClear = true })
                    PillChip("Shuffle", selected = AppState.shuffle, onClick = AppState::toggleShuffle, icon = Icons.Default.Shuffle)
                    ActionPill(Icons.Default.PlaylistAdd, "Save as playlist", onClick = { AppState.createPlaylist(AppState.queue.toList()) })
                    ActionPill(Icons.Default.Download, "Download all", onClick = {
                        val n = Downloads.enqueueAll(context, AppState.queue.toList())
                        AppState.toast(if (n == 0) "Everything is already downloaded" else "Downloading $n songs")
                    })
                }
            }
            if (AppState.queue.isEmpty()) {
                Text("Your queue is empty", color = LiquidColors.Muted, modifier = Modifier.padding(24.dp))
            } else {
                LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                    // Stable keys (url + occurrence) so moves and removals animate.
                    val keys = run {
                        val seen = HashMap<String, Int>()
                        AppState.queue.map { t -> val n = (seen[t.url] ?: 0) + 1; seen[t.url] = n; "${t.url}#$n" }
                    }
                    itemsIndexed(AppState.queue, key = { i, _ -> keys.getOrElse(i) { "i$i" } }) { i, t ->
                        SongRow(
                            t,
                            modifier = Modifier.animateItem(),
                            onClick = { AppState.skipTo(i) },
                            onMenu = null
                        ) {
                            if (i > 0) IconButton(onClick = { AppState.moveInQueue(i, i - 1) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.KeyboardArrowUp, "Move up", tint = LiquidColors.Muted)
                            }
                            if (i < AppState.queue.lastIndex) IconButton(onClick = { AppState.moveInQueue(i, i + 1) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.KeyboardArrowDown, "Move down", tint = LiquidColors.Muted)
                            }
                            IconButton(onClick = {
                                AppState.removeFromQueue(i)
                                scope.launch {
                                    snackbar.currentSnackbarData?.dismiss()
                                    val r = snackbar.showSnackbar("Removed “${t.title}”", actionLabel = "Undo", duration = SnackbarDuration.Short)
                                    if (r == SnackbarResult.ActionPerformed) AppState.insertInQueue(i, t)
                                }
                            }) { Icon(Icons.Default.Close, "Remove", tint = LiquidColors.Muted) }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Clear queue?",
            text = "All ${AppState.queue.size} songs will be removed and playback stops.",
            confirmLabel = "Clear",
            onConfirm = { AppState.clearQueue { undo -> offerUndo("Queue cleared", undo) } },
            onDismiss = { confirmClear = false }
        )
    }
}

@Composable
fun LyricsPanel(track: Track) {
    var lyrics by remember(track.url) { mutableStateOf<Lyrics.Result?>(null) }
    var loading by remember(track.url) { mutableStateOf(true) }
    LaunchedEffect(track.url) {
        loading = true
        lyrics = try { Lyrics.fetch(track) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        loading = false
    }
    val result = lyrics
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            loading -> CircularProgressIndicator(color = Color.White)
            result == null || result.isEmpty -> Text("No lyrics found for this song", color = LiquidColors.Muted)
            result.synced.isNotEmpty() -> SyncedLyrics(result.synced)
            else -> Text(
                result.plain.orEmpty(),
                color = Color.White,
                fontSize = 18.sp,
                lineHeight = 28.sp,
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)
            )
        }
    }
}

@Composable
private fun SyncedLyrics(lines: List<Lyrics.Line>) {
    val listState = rememberLazyListState()
    val position = AppState.positionMs
    val active = remember(position, lines) { lines.indexOfLast { it.timeMs <= position + 300 } }
    LaunchedEffect(active) {
        if (active >= 0) listState.animateScrollToItem((active - 2).coerceAtLeast(0))
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp)) {
        itemsIndexed(lines) { i, line ->
            Text(
                line.text.ifBlank { "♪" },
                color = when {
                    i == active -> Color.White
                    else -> Color.White.copy(alpha = 0.4f)
                },
                fontSize = 22.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { if (AppState.durationMs > 0) AppState.seekTo(line.timeMs.toFloat() / AppState.durationMs) }
                    .padding(vertical = 8.dp)
            )
        }
    }
}

/** Songs related to the one playing, from YouTube. */
@Composable
fun RelatedList(track: Track) {
    var related by remember(track.url) { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(track.url) {
        related = try {
            Extractor.getRelated(track.url, track.artist, track.title)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    val list = related
    when {
        list == null -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) }
        list.isEmpty() -> Text("No related songs found", color = LiquidColors.Muted, modifier = Modifier.padding(24.dp))
        else -> LazyColumn {
            item {
                TextButton(onClick = { AppState.addAllToQueue(list) }, modifier = Modifier.padding(start = 8.dp)) {
                    Icon(Icons.Default.QueueMusic, null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Add all to queue", color = Color.White)
                }
            }
            itemsIndexed(list) { i, t -> SongRow(t, onClick = { AppState.playSong(list, i) }) }
        }
    }
}
