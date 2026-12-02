package com.liquidmusic.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.compose.SubcomposeAsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Playlist
import com.liquidmusic.app.data.Track
import com.liquidmusic.app.data.coverModel
import com.liquidmusic.app.data.formatTime
import com.liquidmusic.app.ui.theme.LiquidColors
import com.liquidmusic.app.ui.theme.SectionTitleStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ------------------------------------------------------------------
// Artwork
// ------------------------------------------------------------------

/** Album art with a music-note placeholder when there's no image or it fails to load. */
@Composable
fun Cover(raw: String?, size: Dp, modifier: Modifier = Modifier, corner: Dp = 8.dp, shape: Shape = RoundedCornerShape(corner)) {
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

/** Gradient tile with a big icon, used for automatic playlists (Liked songs, Downloads…). */
@Composable
fun GradientArt(icon: ImageVector, colors: List<Color>, modifier: Modifier = Modifier, iconSize: Dp = 56.dp) {
    Box(
        modifier.background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(iconSize))
    }
}

/** Gradient colours derived from the accent so auto playlists match the user's theme. */
fun accentGradient(accent: Color): List<Color> = listOf(lerp(accent, Color(0xFF7C3AED), 0.45f), lerp(accent, Color(0xFFEC4899), 0.55f))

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

/** Three bouncing bars shown on the song that's playing. */
@Composable
fun EqualizerBars(playing: Boolean, modifier: Modifier = Modifier, color: Color = Color.White, height: Dp = 18.dp) {
    val t = rememberInfiniteTransition(label = "eq")
    val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(380), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(1f, 0.3f, infiniteRepeatable(tween(460), RepeatMode.Reverse), label = "b")
    val c by t.animateFloat(0.4f, 0.9f, infiniteRepeatable(tween(330), RepeatMode.Reverse), label = "c")
    Row(
        modifier.height(height),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(a, b, c).forEach { h ->
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight(if (playing) h else 0.3f)
                    .background(color, RoundedCornerShape(1.dp))
            )
        }
    }
}

// ------------------------------------------------------------------
// Rows, tiles and cards
// ------------------------------------------------------------------

/** "Song • Artist • 3:21" style subtitle. */
fun trackSubtitle(t: Track, prefix: String? = null): String =
    listOfNotNull(prefix, t.artist.takeIf { it.isNotBlank() }, t.duration.takeIf { it > 0 }?.let { formatTime(it * 1000L) })
        .joinToString(" • ")

/** Flat list row: art, two lines of text, trailing slot. */
@Composable
fun ListRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    art: @Composable () -> Unit,
    titleColor: Color = LiquidColors.OnPrimaryText,
    badge: (@Composable () -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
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

/** A song in any list. Tapping ⋮ opens the shared action sheet. */
@Composable
fun SongRow(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitlePrefix: String? = null,
    number: Int? = null,
    onMenu: (() -> Unit)? = { AppState.openSheet(track) },
    trailing: @Composable RowScope.() -> Unit = {}
) {
    val isCurrent = AppState.current?.url == track.url && track.url.isNotBlank()
    val offline = track.isLocal || AppState.downloadedPath(track.url) != null
    ListRow(
        title = track.title,
        subtitle = trackSubtitle(track, subtitlePrefix),
        onClick = onClick,
        modifier = modifier,
        titleColor = if (isCurrent) AppState.accentColor else LiquidColors.OnPrimaryText,
        art = {
            if (number != null && !isCurrent) {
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
        badge = if (offline && AppState.showOfflineBadge) {
            {
                Icon(Icons.Default.OfflinePin, "Downloaded", tint = LiquidColors.Muted, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
            }
        } else null,
        trailing = {
            trailing()
            if (onMenu != null) IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, "More", tint = LiquidColors.OnPrimaryText) }
        }
    )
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
            .then(if (isCurrent) Modifier.border(3.dp, AppState.accentColor, RoundedCornerShape(14.dp)) else Modifier)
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

// ------------------------------------------------------------------
// Headers, chips, text
// ------------------------------------------------------------------

/** Big section title with an optional "more" chevron. */
@Composable
fun HomeSection(title: String, modifier: Modifier = Modifier, caption: String? = null, onMore: (() -> Unit)? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onMore != null) Modifier.clickable(onClick = onMore) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            caption?.let { Text(it.uppercase(), color = LiquidColors.Muted, style = MaterialTheme.typography.labelMedium) }
            Text(title, style = SectionTitleStyle, color = LiquidColors.OnPrimaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onMore != null) Icon(Icons.Default.ChevronRight, "More", tint = LiquidColors.OnPrimaryText, modifier = Modifier.size(28.dp))
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, action: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = LiquidColors.OnPrimaryText, modifier = Modifier.weight(1f))
        action()
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.headlineMedium, color = LiquidColors.OnPrimaryText, modifier = modifier)
}

/** Rounded filter chip: translucent when idle, white when selected (animated). Label may be empty for an icon-only chip. */
@Composable
fun PillChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val bg by animateColorAsState(if (selected) AppState.accentColor else LiquidColors.Chip, tween(220), label = "chipBg")
    val fg by animateColorAsState(if (selected) LiquidColors.Base else LiquidColors.OnPrimaryText, tween(220), label = "chipFg")
    Row(
        modifier
            .pressable(pressedScale = 0.92f, onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .padding(horizontal = if (label.isEmpty()) 10.dp else 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, label.ifEmpty { null }, tint = fg, modifier = Modifier.size(18.dp))
            if (label.isNotEmpty()) Spacer(Modifier.width(6.dp))
        }
        if (label.isNotEmpty()) Text(label, color = fg, fontWeight = FontWeight.Medium)
    }
}

/**
 * Labelled button with an icon — used wherever an action used to be an unlabelled icon.
 * [primary] = solid white (main action), otherwise translucent.
 */
@Composable
fun ActionPill(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true) {
    Row(
        modifier
            .pressable(enabled = enabled, onClick = onClick)
            .clip(RoundedCornerShape(50))
            .background(if (primary) AppState.accentColor else LiquidColors.Chip)
            .padding(horizontal = if (primary) 22.dp else 16.dp, vertical = if (primary) 12.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        val tint = when {
            !enabled -> LiquidColors.Muted
            primary -> LiquidColors.Base
            else -> LiquidColors.OnPrimaryText
        }
        Icon(icon, null, tint = tint, modifier = Modifier.size(if (primary) 22.dp else 18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = tint, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun liquidFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = LiquidColors.OnPrimaryText,
    unfocusedTextColor = LiquidColors.OnPrimaryText,
    focusedBorderColor = Color.Transparent,
    unfocusedBorderColor = Color.Transparent,
    cursorColor = AppState.accentColor,
    focusedContainerColor = LiquidColors.Chip,
    unfocusedContainerColor = LiquidColors.Chip
)

@Composable
fun accentChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = LiquidColors.Chip,
    selectedContainerColor = Color.White,
    selectedLabelColor = Color.Black,
    selectedLeadingIconColor = Color.Black,
    labelColor = LiquidColors.OnPrimaryText
)

// ------------------------------------------------------------------
// Dialogs
// ------------------------------------------------------------------

@Composable
fun TextInputDialog(
    title: String,
    placeholder: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = ""
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LiquidColors.Elevated,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(placeholder) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = liquidFieldColors()
            )
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }, enabled = text.isNotBlank()) {
                Text(confirmLabel, color = AppState.accentColor)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = LiquidColors.OnPrimaryText) } }
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LiquidColors.Elevated,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirmLabel, color = LiquidColors.Danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = LiquidColors.OnPrimaryText) } }
    )
}

@Composable
fun PlaylistPicker(playlists: List<Playlist>, onPick: (Playlist) -> Unit, onNew: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LiquidColors.Elevated,
        title = { Text("Save to playlist") },
        text = {
            Column {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onNew() }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).background(LiquidColors.Recessed), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, null, tint = Color.White)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("New playlist", color = LiquidColors.OnPrimaryText, fontWeight = FontWeight.Medium)
                }
                playlists.forEach { pl ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onPick(pl) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).background(LiquidColors.Recessed), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.QueueMusic, null, tint = LiquidColors.Muted)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pl.name, color = LiquidColors.OnPrimaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${pl.count} songs", color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = LiquidColors.OnPrimaryText) } }
    )
}

val CircleShapeArt = CircleShape
