package com.liquidmusic.app.ui.components

import com.liquidmusic.app.data.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Track
import com.liquidmusic.app.data.formatTime
import com.liquidmusic.app.ui.theme.LiquidColors

/* Song and media rows, tiles and cards used across screens. */

/** "Song • Artist • 3:21" style subtitle. */
fun trackSubtitle(t: Track, prefix: String? = null): String =
    listOfNotNull(prefix, t.artist.takeIf { it.isNotBlank() }, t.duration.takeIf { it > 0 }?.let { formatTime(it * 1000L) })
        .joinToString(" • ")

/** Flat list row: art, two lines of text, trailing slot. [onLongClick] is optional (used for selecting). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    art: @Composable () -> Unit,
    titleColor: Color = LiquidColors.OnPrimaryText,
    badge: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (onLongClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                else Modifier.clickable(onClick = onClick)
            )
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        art()
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                badge?.invoke()
                Text(subtitle, color = LiquidColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
        }
        trailing()
    }
}

/**
 * A song in any list. Tapping ⋮ opens the shared action sheet.
 *
 * [selected] is null normally; while a list is in selection mode it is true or
 * false, the art shows a check mark and the ⋮ button is hidden.
 */
@Composable
fun SongRow(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitlePrefix: String? = null,
    number: Int? = null,
    onMenu: (() -> Unit)? = { AppState.openSheet(track) },
    onLongClick: (() -> Unit)? = null,
    selected: Boolean? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    val isCurrent = AppState.current?.url == track.url && track.url.isNotBlank()
    val offline = track.isLocal || AppState.downloadedPath(track.url) != null
    ListRow(
        title = track.title,
        subtitle = trackSubtitle(track, subtitlePrefix),
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = if (selected == true) modifier.background(Settings.accent.copy(alpha = 0.14f)) else modifier,
        titleColor = if (isCurrent) Settings.accent else LiquidColors.OnPrimaryText,
        art = {
            if (selected != null) {
                SelectableArt(track.thumbnail, selected)
            } else if (number != null && !isCurrent) {
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                    Text("$number", color = LiquidColors.Muted, style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Box(contentAlignment = Alignment.Center) {
                    Cover(track.thumbnail, 56.dp, corner = 4.dp)
                    if (isCurrent) {
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.45f)))
                        EqualizerBars(AppState.isPlaying)
                    }
                }
            }
        },
        badge = if (offline && Settings.showOfflineBadge) {
            {
                Icon(Icons.Default.OfflinePin, "Downloaded", tint = LiquidColors.Muted, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
            }
        } else null,
        trailing = {
            trailing()
            if (onMenu != null && selected == null) IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, "More", tint = LiquidColors.OnPrimaryText) }
        }
    )
}

/** Cover with a round check in the corner, for selection mode. */
@Composable
private fun SelectableArt(thumbnail: String, selected: Boolean) {
    Box(Modifier.size(56.dp)) {
        Cover(thumbnail, 56.dp, corner = 4.dp)
        if (selected) Box(Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.35f)))
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(3.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) Settings.accent else Color.Black.copy(alpha = 0.55f))
                .border(1.5.dp, if (selected) Settings.accent else Color.White.copy(alpha = 0.85f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Icon(Icons.Default.Check, "Selected", tint = LiquidColors.Base, modifier = Modifier.size(15.dp))
        }
    }
}

/** Compact row used in the paged "Quick picks" grid. */
@Composable
fun QuickPickRow(track: Track, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val isCurrent = AppState.current?.url == track.url
    Row(
        modifier.pressable(pressedScale = 0.97f, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.Center) {
            Cover(track.thumbnail, 52.dp, corner = 4.dp)
            if (isCurrent) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.45f)))
                EqualizerBars(AppState.isPlaying, height = 16.dp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, color = LiquidColors.OnPrimaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Text(track.artist, color = LiquidColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
        IconButton(onClick = { AppState.openSheet(track) }) { Icon(Icons.Default.MoreVert, "More", tint = LiquidColors.Muted) }
    }
}

/** Square tile with the title on the art ("Listen again" grid). */
@Composable
fun GridTile(track: Track, size: Dp, onClick: () -> Unit) {
    val isCurrent = AppState.current?.url == track.url
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .pressable(onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .then(if (isCurrent) Modifier.border(3.dp, Settings.accent, RoundedCornerShape(14.dp)) else Modifier)
    ) {
        CoverFill(track.thumbnail, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))
            )
        )
        if (isCurrent) EqualizerBars(AppState.isPlaying, Modifier.align(Alignment.Center), height = 28.dp)
        Text(
            track.title,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
        )
    }
}

/** Carousel card: big square art, title, subtitle. */
@Composable
fun MediaCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    width: Dp = 168.dp,
    shape: Shape = RoundedCornerShape(14.dp),
    art: @Composable (Modifier) -> Unit
) {
    Column(Modifier.width(width).pressable(onClick = onClick)) {
        art(Modifier.size(width).clip(shape))
        Spacer(Modifier.height(8.dp))
        Text(title, color = LiquidColors.OnPrimaryText, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = LiquidColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    }
}
