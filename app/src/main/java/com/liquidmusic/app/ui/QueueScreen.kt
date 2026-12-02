package com.liquidmusic.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The "Up next" list shown in the player's sheet. */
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

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp)) {
                Text("Playing from your queue", color = Color.White, style = MaterialTheme.typography.titleSmall)
                val totalSec = AppState.queue.sumOf { it.duration.toLong() }
                Text(
                    "${AppState.queue.size} songs" + if (totalSec > 0) " • ${formatTime(totalSec * 1000L)}" else "",
                    color = LiquidColors.Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (AppState.queue.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item { PillChip("Shuffle", selected = AppState.shuffle, onClick = AppState::toggleShuffle, icon = Icons.Default.Shuffle) }
                    item { ActionPill(Icons.Default.PlaylistAdd, "Save as playlist", onClick = { AppState.createPlaylist(AppState.queue.toList()) }) }
                    item {
                        ActionPill(Icons.Default.Download, "Download all", onClick = {
                            val n = Downloads.enqueueAll(context, AppState.queue.toList())
                            AppState.toast(if (n == 0) "Everything is already downloaded" else "Downloading $n songs")
                        })
                    }
                    item { ActionPill(Icons.Default.ClearAll, "Clear", onClick = { confirmClear = true }) }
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
            text = "All ${AppState.queue.size} songs will be removed from the queue.",
            confirmLabel = "Clear",
            onConfirm = { AppState.clearQueue() },
            onDismiss = { confirmClear = false }
        )
    }
}
