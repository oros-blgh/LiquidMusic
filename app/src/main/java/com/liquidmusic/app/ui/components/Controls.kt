package com.liquidmusic.app.ui.components

import com.liquidmusic.app.data.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.launch

/* Buttons, chips and small interactive controls. */

/** Rounded filter chip: translucent when idle, white when selected (animated). Label may be empty for an icon-only chip. */
@Composable
fun PillChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val bg by animateColorAsState(if (selected) Settings.accent else LiquidColors.Chip, tween(220), label = "chipBg")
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
 * [compact] trims the sides, for pills that share a row in equal widths.
 */
@Composable
fun ActionPill(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, compact: Boolean = false) {
    Row(
        modifier
            .pressable(enabled = enabled, onClick = onClick)
            .clip(RoundedCornerShape(50))
            .background(if (primary) Settings.accent else LiquidColors.Chip)
            .padding(horizontal = if (compact) 8.dp else if (primary) 22.dp else 16.dp, vertical = if (primary) 12.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        val tint = when {
            !enabled -> LiquidColors.Muted
            primary -> LiquidColors.Base
            else -> LiquidColors.OnPrimaryText
        }
        Icon(icon, null, tint = tint, modifier = Modifier.size(if (primary) 22.dp else 18.dp))
        Spacer(Modifier.width(if (compact) 6.dp else 8.dp))
        Text(label, color = tint, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun liquidFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = LiquidColors.OnPrimaryText,
    unfocusedTextColor = LiquidColors.OnPrimaryText,
    focusedBorderColor = Color.Transparent,
    unfocusedBorderColor = Color.Transparent,
    cursorColor = Settings.accent,
    focusedContainerColor = LiquidColors.Chip,
    unfocusedContainerColor = LiquidColors.Chip
)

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
                tint = if (isLiked) Settings.accent else idleTint,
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
