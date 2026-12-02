package com.liquidmusic.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.launch

/** Springy "press down" feedback plus the normal ripple. Use instead of `clickable` on cards, tiles and buttons. */
fun Modifier.pressable(enabled: Boolean = true, pressedScale: Float = 0.95f, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
        label = "press"
    )
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = interaction, indication = LocalIndication.current, enabled = enabled, onClick = onClick)
}

/** Moving highlight used on loading placeholders. */
fun Modifier.shimmer(): Modifier = composed {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "shimmerX"
    )
    val base = LiquidColors.Recessed
    val highlight = Color(0xFF3A3A3A)
    background(
        Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(x * 700f, 0f),
            end = Offset(x * 700f + 500f, 300f)
        )
    )
}

/** Grey placeholder block with shimmer. */
@Composable
fun SkeletonBox(modifier: Modifier, corner: Dp = 6.dp) {
    Box(modifier.clip(RoundedCornerShape(corner)).shimmer())
}

/** Placeholder for a song row while results load. */
@Composable
fun SkeletonRow() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        SkeletonBox(Modifier.size(56.dp), corner = 4.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).padding(top = 8.dp)) {
            SkeletonBox(Modifier.fillMaxWidth(0.7f).height(14.dp))
            Spacer(Modifier.height(8.dp))
            SkeletonBox(Modifier.fillMaxWidth(0.4f).height(12.dp))
        }
    }
}

@Composable
fun SkeletonList(rows: Int = 6) {
    Column { repeat(rows) { SkeletonRow() } }
}

/** Heart that pops when tapped. */
@Composable
fun LikeButton(liked: Boolean, onToggle: () -> Unit, size: Dp = 26.dp, idleTint: Color = Color.White) {
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    IconButton(onClick = {
        onToggle()
        scope.launch {
            scale.animateTo(1.35f, tween(110))
            scale.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMediumLow))
        }
    }) {
        AnimatedContent(
            targetState = liked,
            transitionSpec = { (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.6f) + fadeOut()) },
            label = "like"
        ) { isLiked ->
            Icon(
                if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                if (isLiked) "Unlike" else "Like",
                tint = if (isLiked) AppState.accentColor else idleTint,
                modifier = Modifier.size(size).graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            )
        }
    }
}

/** Play ↔ pause icon that morphs with a quick scale + fade. */
@Composable
fun PlayPauseIcon(showPause: Boolean, tint: Color, size: Dp) {
    AnimatedContent(
        targetState = showPause,
        transitionSpec = { (scaleIn(initialScale = 0.5f) + fadeIn(tween(150))) togetherWith (scaleOut(targetScale = 0.5f) + fadeOut(tween(100))) },
        label = "playPause"
    ) { pause ->
        Icon(
            if (pause) Icons.Default.Pause else Icons.Default.PlayArrow,
            if (pause) "Pause" else "Play",
            tint = tint,
            modifier = Modifier.size(size)
        )
    }
}
