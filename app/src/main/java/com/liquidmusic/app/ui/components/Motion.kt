package com.liquidmusic.app.ui.components

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.liquidmusic.app.data.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.liquidmusic.app.ui.theme.LiquidColors

/* Press feedback and loading placeholders. */

/** Springy "press down" feedback plus the normal ripple. Use instead of `clickable` on cards, tiles and buttons. */
fun Modifier.pressable(enabled: Boolean = true, pressedScale: Float = 0.95f, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !Settings.reduceMotion) pressedScale else 1f,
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

/** Short vibrations for taps, honouring the "Haptic feedback" setting. */
class Haptics(private val feedback: HapticFeedback) {
    /** A light tick: tab switches, skipping, play/pause. */
    fun tick() {
        if (Settings.haptics) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    /** A firmer bump for confirmations such as liking a song. */
    fun confirm() {
        if (Settings.haptics) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { Haptics(feedback) }
}
