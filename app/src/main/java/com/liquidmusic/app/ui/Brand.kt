package com.liquidmusic.app.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The Liquid mark (same geometry as the launcher icon): a ring holding liquid,
 * with a wave for its surface. Drawn on a 108-unit grid, scaled to [size].
 */
@Composable
fun LiquidMark(size: Dp, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val k = this.size.minDimension / 64f   // the mark spans 22..86 of the 108 units
        fun x(v: Float) = (v - 22f) * k
        fun y(v: Float) = (v - 22f) * k
        drawCircle(color, radius = 28f * k, center = Offset(x(54f), y(54f)), style = Stroke(width = 5.5f * k))
        val p = Path().apply {
            moveTo(x(32.55f), y(56.33f))
            cubicTo(x(39.65f), y(50.5f), x(46.88f), y(50.5f), x(54f), y(56.33f))
            cubicTo(x(61.12f), y(62.17f), x(68.35f), y(62.17f), x(75.45f), y(56.33f))
            // lower half of the inner disc, back to the start
            arcTo(
                rect = androidx.compose.ui.geometry.Rect(Offset(x(54f), y(54f)), 21.58f * k),
                startAngleDegrees = 6.2f,
                sweepAngleDegrees = 167.6f,
                forceMoveTo = false
            )
            close()
        }
        drawPath(p, color)
    }
}

/**
 * Player scrubber. A thick rounded bar that fills like a level; it thickens and
 * shows a thumb while you drag. Tap anywhere to jump.
 */
@Composable
fun LiquidScrubber(
    progress: Float,
    onSeekPreview: (Float) -> Unit,
    onSeek: (Float) -> Unit,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val thickness by animateDpAsState(if (dragging) 10.dp else 6.dp, label = "scrubThickness")
    val shown = if (dragging) dragValue else progress

    Canvas(
        modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val f = (pos.x / size.width).coerceIn(0f, 1f)
                    onSeek(f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { pos ->
                        dragging = true
                        dragValue = (pos.x / size.width).coerceIn(0f, 1f)
                        onSeekPreview(dragValue)
                    },
                    onDragEnd = { dragging = false; onSeek(dragValue) },
                    onDragCancel = { dragging = false }
                ) { change, _ ->
                    dragValue = (change.position.x / size.width).coerceIn(0f, 1f)
                    onSeekPreview(dragValue)
                }
            }
    ) {
        val t = thickness.toPx()
        val cy = size.height / 2f
        val start = t / 2f
        val end = size.width - t / 2f
        drawLine(trackColor, Offset(start, cy), Offset(end, cy), strokeWidth = t, cap = StrokeCap.Round)
        val fx = start + (end - start) * shown.coerceIn(0f, 1f)
        if (shown > 0f) drawLine(color, Offset(start, cy), Offset(fx, cy), strokeWidth = t, cap = StrokeCap.Round)
        if (dragging) drawCircle(color, radius = t * 1.1f, center = Offset(fx, cy))
    }
}
