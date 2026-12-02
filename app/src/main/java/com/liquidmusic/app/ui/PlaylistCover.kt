package com.liquidmusic.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Playlist
import com.liquidmusic.app.ui.theme.LiquidColors

/**
 * A playlist's cover. If [playlist] has a custom [Playlist.cover], it's shown as the whole image;
 * otherwise a 2×2 mosaic of its first song covers; and otherwise a tinted placeholder with a music icon.
 */
@Composable
fun PlaylistCover(playlist: Playlist, size: Dp, modifier: Modifier = Modifier, corner: Dp = 6.dp) {
    PlaylistCoverContent(playlist.cover, playlist.tileCovers, modifier.size(size).clip(RoundedCornerShape(corner)))
}

/** Variant that fills its modifier bounds (used in big header art). */
@Composable
fun PlaylistCoverFill(playlist: Playlist, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(14.dp)) {
    PlaylistCoverContent(playlist.cover, playlist.tileCovers, modifier.clip(shape))
}

@Composable
private fun PlaylistCoverContent(cover: String?, tiles: List<String>, modifier: Modifier) {
    val valid = tiles.filter { it.isNotBlank() }
    when {
        !cover.isNullOrBlank() -> CoverFill(cover, modifier, iconSize = 48.dp)
        valid.size >= 2 -> Mosaic(valid.take(4), modifier)
        valid.isNotEmpty() -> CoverFill(valid.first(), modifier, iconSize = 48.dp)
        else -> EmptyPlaylistArt(modifier)
    }
}

@Composable
private fun Mosaic(covers: List<String>, modifier: Modifier) {
    // 2×2 grid (or 2×1 if only two covers). Each tile is edge-to-edge.
    Column(modifier.background(LiquidColors.Recessed)) {
        if (covers.size >= 3) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                CoverFill(covers[0], Modifier.weight(1f).fillMaxHeight(), iconSize = 24.dp)
                CoverFill(covers[1], Modifier.weight(1f).fillMaxHeight(), iconSize = 24.dp)
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                CoverFill(covers[2], Modifier.weight(1f).fillMaxHeight(), iconSize = 24.dp)
                // Use covers[3] when available, otherwise repeat the first so the grid never has a blank cell.
                CoverFill(covers.getOrNull(3) ?: covers[0], Modifier.weight(1f).fillMaxHeight(), iconSize = 24.dp)
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                CoverFill(covers[0], Modifier.weight(1f).fillMaxHeight(), iconSize = 32.dp)
                CoverFill(covers[1], Modifier.weight(1f).fillMaxHeight(), iconSize = 32.dp)
            }
        }
    }
}

/** Tinted placeholder for empty playlists — subtle gradient so it doesn't look broken. */
@Composable
private fun EmptyPlaylistArt(modifier: Modifier) {
    Box(
        modifier.background(
            Brush.linearGradient(
                listOf(LiquidColors.Recessed, LiquidColors.Elevated)
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Default.QueueMusic, null, tint = LiquidColors.Muted)
    }
}
