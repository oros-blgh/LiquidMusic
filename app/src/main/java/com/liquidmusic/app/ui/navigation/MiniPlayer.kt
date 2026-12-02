package com.liquidmusic.app.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Prefs
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.ui.components.Cover
import com.liquidmusic.app.ui.components.LikeButton
import com.liquidmusic.app.ui.components.PlayPauseIcon
import com.liquidmusic.app.ui.components.rememberCoverColor
import com.liquidmusic.app.ui.components.rememberHaptics
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlin.math.abs

/**
 * The floating mini player above the dock.
 *
 * Tap or swipe up to open the full player. With gestures on, swipe sideways
 * to skip and swipe down to stop.
 */
@Composable
fun MiniPlayer(onOpen: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val track = AppState.current ?: return

    val artColor = rememberCoverColor(track.thumbnail, fallback = LiquidColors.Elevated)
    val background = if (Settings.artColors) lerp(LiquidColors.Elevated, artColor, 0.6f) else LiquidColors.Elevated
    val progress by animateFloatAsState(AppState.progress, tween(500), label = "miniProgress")
    val subtle = Color.White.copy(alpha = 0.75f)

    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val gestures = if (!Settings.miniPlayerGestures) {
        Modifier
    } else {
        Modifier.pointerInput(Unit) {
            detectDragGestures(
                onDragEnd = {
                    val vertical = abs(dragY) > abs(dragX)
                    when {
                        vertical && dragY < -60f -> onOpen()
                        vertical && dragY > 120f -> AppState.close()
                        dragX < -140f -> { haptics.tick(); AppState.next() }
                        dragX > 140f -> { haptics.tick(); AppState.prev() }
                    }
                    dragX = 0f
                    dragY = 0f
                },
                onDragCancel = { dragX = 0f; dragY = 0f }
            ) { _, amount ->
                dragX += amount.x
                dragY += amount.y
            }
        }
    }

    Box(
        Modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .fillMaxWidth()
            .graphicsLayer {
                translationX = dragX * 0.4f
                translationY = (dragY * 0.5f).coerceAtLeast(0f)
            }
            .clip(RoundedCornerShape(20.dp))
            .background(background)
            .then(gestures)
            .clickable(onClick = onOpen)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedContent(
                targetState = track,
                contentKey = { it.url },
                transitionSpec = {
                    (slideInHorizontally(tween(280)) { it / 3 } + fadeIn(tween(280))) togetherWith fadeOut(tween(150))
                },
                label = "miniTrack",
                modifier = Modifier.weight(1f)
            ) { t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(t.thumbnail, 48.dp, corner = 10.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text(
                            AppState.playError ?: t.artist,
                            color = if (AppState.playError != null) LiquidColors.Danger else subtle,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (Prefs.miniLike.value) LikeButton(AppState.isLiked(track), onToggle = { AppState.toggleLike(context, track) }, size = 22.dp, idleTint = subtle)
            Box(contentAlignment = Alignment.Center) {
                if (AppState.buffering) {
                    CircularProgressIndicator(Modifier.size(40.dp), color = Color.White.copy(alpha = 0.5f), strokeWidth = 2.dp)
                }
                IconButton(onClick = { haptics.tick(); AppState.toggle() }) {
                    PlayPauseIcon(AppState.showPauseButton, tint = Color.White, size = 30.dp)
                }
            }
            if (Prefs.miniNext.value) IconButton(onClick = { haptics.tick(); AppState.next() }) {
                Icon(Icons.Filled.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }
        // Hairline progress bar along the bottom edge.
        if (Prefs.miniProgress.value) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.18f)))
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(2.dp).background(Color.White))
        }
    }
}
