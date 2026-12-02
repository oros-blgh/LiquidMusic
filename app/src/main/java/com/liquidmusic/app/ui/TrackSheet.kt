package com.liquidmusic.app.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The one action sheet for every song in the app (opened via AppState.openSheet).
 * [onSearchArtist] lets the sheet jump to Search for the artist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackActionsSheet(request: SheetRequest, onDismiss: () -> Unit, onSearchArtist: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { MusicDb.get(context) }
    val track = request.track
    val lib = request.libraryTrack
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var confirmDelete by remember { mutableStateOf(false) }

    val liked = AppState.isLiked(track)
    val downloaded = track.isLocal || AppState.downloadedPath(track.url) != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LiquidColors.Elevated,
        dragHandle = { BottomSheetDefaults.DragHandle(color = LiquidColors.Muted) }
    ) {
        // Header
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(track.thumbnail, 52.dp, corner = 4.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, color = LiquidColors.OnPrimaryText, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = LiquidColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LikeButton(liked, onToggle = { AppState.toggleLike(context, track) })
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = LiquidColors.SoftBorder)

        fun act(block: () -> Unit) {
            block()
            onDismiss()
        }

        Column(Modifier.padding(bottom = 24.dp)) {
            if (!track.isLocal && track.url.startsWith("http")) {
                SheetItem(Icons.Default.Radio, "Start radio") { act { AppState.startRadio(track) } }
            }
            SheetItem(Icons.Default.PlaylistPlay, "Play next") { act { AppState.playNextInQueue(track) } }
            SheetItem(Icons.Default.QueueMusic, "Add to queue") { act { AppState.addToQueue(track) } }
            SheetItem(Icons.Default.PlaylistAdd, "Save to playlist") { act { AppState.addToPlaylist(listOf(track)) } }
            if (request.playlistId != null && request.playlistPosition != null) {
                SheetItem(Icons.Default.PlaylistRemove, "Remove from this playlist") {
                    act {
                        scope.launch {
                            withContext(Dispatchers.IO) { db.removeFromPlaylist(request.playlistId, request.playlistPosition) }
                            AppState.onLibraryChanged(context)
                            AppState.toast("Removed from playlist")
                        }
                    }
                }
            }
            when {
                downloaded -> SheetItem(Icons.Default.DownloadDone, "Downloaded", enabled = false) {}
                else -> SheetItem(Icons.Default.Download, "Download") {
                    act {
                        Downloads.enqueue(context, track)
                        AppState.toast("Downloading “${track.title}”")
                    }
                }
            }
            if (track.artist.isNotBlank() && track.artist != "Unknown") {
                SheetItem(Icons.Default.Person, "Go to artist") { act { onSearchArtist(track.artist) } }
            }
            if (track.url.startsWith("http")) {
                SheetItem(Icons.Default.Share, "Share") {
                    act {
                        context.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, "${track.title} – ${track.artist}\n${track.url}"),
                                "Share"
                            )
                        )
                    }
                }
            }
            if (lib != null) {
                SheetItem(Icons.Default.Delete, "Remove from library", tint = LiquidColors.Danger) { confirmDelete = true }
            }
        }
    }

    if (confirmDelete && lib != null) {
        ConfirmDialog(
            title = "Remove from library?",
            text = when {
                lib.path.startsWith("content:") -> "“${lib.title}” will be removed from your library. The file on your phone is kept."
                lib.path.startsWith("http") -> "“${lib.title}” will be removed from your library."
                else -> "“${lib.title}” and its downloaded file will be deleted."
            },
            confirmLabel = "Remove",
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) { db.deleteTrack(context, lib) }
                    AppState.onLibraryChanged(context)
                }
                onDismiss()
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

@Composable
private fun SheetItem(
    icon: ImageVector,
    label: String,
    tint: Color = LiquidColors.OnPrimaryText,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (enabled) tint else LiquidColors.Muted)
        Spacer(Modifier.width(24.dp))
        Text(label, color = if (enabled) tint else LiquidColors.Muted, style = MaterialTheme.typography.bodyLarge)
    }
}
