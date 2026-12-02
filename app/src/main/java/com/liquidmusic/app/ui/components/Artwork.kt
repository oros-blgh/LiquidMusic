package com.liquidmusic.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.compose.SubcomposeAsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.liquidmusic.app.data.Playlist
import com.liquidmusic.app.data.Prefs
import com.liquidmusic.app.data.coverModel
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/* Album art, playlist covers and the covers of the automatic playlists. */

/** Album art with a music-note placeholder when there's no image or it fails to load. */
@Composable
fun Cover(
    raw: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    corner: Dp = 8.dp,
    shape: Shape = RoundedCornerShape(corner * Prefs.corners.value.factor)
) {
    CoverFill(raw, modifier.size(size).clip(shape), iconSize = size / 2.5f)
}

/** Album art that fills whatever size the modifier gives it. */
@Composable
fun CoverFill(raw: String?, modifier: Modifier = Modifier, iconSize: Dp = 40.dp) {
    val model = coverModel(raw)
    Box(modifier.background(LiquidColors.Recessed), contentAlignment = Alignment.Center) {
        if (model == null) {
            Icon(Icons.Default.MusicNote, null, tint = LiquidColors.Muted, modifier = Modifier.size(iconSize))
        } else {
            SubcomposeAsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = { Icon(Icons.Default.MusicNote, null, tint = LiquidColors.Muted, modifier = Modifier.size(iconSize)) }
            )
        }
    }
}

/**
 * A dark, saturated colour picked from the artwork (for gradients behind the
 * player and collection headers). Animates when the artwork changes.
 */
@Composable
fun rememberCoverColor(raw: String?, fallback: Color = LiquidColors.Elevated): Color {
    val context = LocalContext.current
    val model = coverModel(raw)
    val picked by produceState(fallback, model) {
        if (model == null) {
            value = fallback
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context).data(model).size(128).allowHardware(false).build()
                val bmp = context.imageLoader.execute(request).drawable?.toBitmap(64, 64) ?: return@withContext fallback
                val p = Palette.from(bmp).generate()
                val swatch = p.darkVibrantSwatch ?: p.vibrantSwatch ?: p.darkMutedSwatch ?: p.dominantSwatch
                swatch?.let { lerp(Color(it.rgb), Color.Black, 0.25f) } ?: fallback
            } catch (e: Exception) {
                fallback
            }
        }
    }
    return animateColorAsState(picked, tween(700), label = "coverColor").value
}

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

/**
 * Covers for the automatic playlists: one flat brand colour and one glyph.
 * The three share the same construction so they read as a family.
 */
@Composable
fun LikedArt(modifier: Modifier = Modifier) =
    FlatArt(LiquidColors.Amber, Icons.Rounded.Favorite, modifier)

@Composable
fun DownloadedArt(modifier: Modifier = Modifier) =
    FlatArt(LiquidColors.Mercury, Icons.Rounded.Download, modifier)

@Composable
fun HistoryArt(modifier: Modifier = Modifier) =
    FlatArt(LiquidColors.OnPrimaryText, Icons.Rounded.History, modifier)

@Composable
private fun FlatArt(color: Color, icon: ImageVector, modifier: Modifier) {
    BoxWithConstraints(modifier.background(color), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = LiquidColors.Base, modifier = Modifier.size(minOf(maxWidth, maxHeight) * 0.42f))
    }
}
