package com.liquidmusic.app.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.liquidmusic.app.data.Prefs
import com.liquidmusic.app.data.ScrubStyle
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.data.formatTime
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** How much the song moves per swipe, depending on how far the finger slid away from the bar. */
internal enum class ScrubSpeed(val factor: Float, val label: String) {
    FULL(1f, "Slide up or down for finer control"),
    HALF(0.5f, "Half speed"),
    QUARTER(0.25f, "Quarter speed"),
    FINE(0.08f, "Fine");

    companion object {
        fun at(distanceDp: Float): ScrubSpeed = when {
            distanceDp < 56f -> FULL
            distanceDp < 120f -> HALF
            distanceDp < 190f -> QUARTER
            else -> FINE
        }
    }
}

/**
 * Player scrubber with a tall touch area.
 *
 * - Drag: the playhead moves with your finger from where it is (no jump on touch).
 * - Slide away from the bar while dragging: slower, finer movement.
 * - Tap: jump there (can be switched off).
 *
 * The song only seeks when you let go; [onSeekPreview] reports the position
 * under your finger meanwhile, and -1 when the drag is over.
 */
@Composable
fun LiquidScrubber(
    trackKey: String,
    progress: Float,
    durationMs: Long,
    playing: Boolean,
    onSeekPreview: (Float) -> Unit,
    onSeek: (Float) -> Unit,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    var dragging by remember(trackKey) { mutableStateOf(false) }
    var pressed by remember(trackKey) { mutableStateOf(false) }
    var dragValue by remember(trackKey) { mutableFloatStateOf(0f) }
    var speed by remember(trackKey) { mutableStateOf(ScrubSpeed.FULL) }
    val haptics = rememberHaptics()

    val latestProgress by rememberUpdatedState(progress)
    val latestSeek by rememberUpdatedState(onSeek)
    val latestPreview by rememberUpdatedState(onSeekPreview)
    val latestHaptics by rememberUpdatedState(haptics)
    val canSeek by rememberUpdatedState(durationMs > 0)

    val look = Prefs.scrubSize.value
    val active = pressed || dragging
    val thickness by animateDpAsState((if (active) look.activeDp else look.restDp).dp, label = "scrubThickness")
    val shown = (if (dragging) dragValue else progress).coerceIn(0f, 1f)

    val wavy = Prefs.scrubStyle.value == ScrubStyle.LIQUID
    val waveHeight by animateFloatAsState(if (wavy && playing && !active && !Settings.reduceMotion) 1f else 0f, label = "wave")
    var phase by remember { mutableFloatStateOf(0f) }
    val animate = wavy && playing && !Settings.reduceMotion
    LaunchedEffect(animate) {
        var last = 0L
        while (animate) {
            withFrameMillis { now ->
                if (last != 0L) phase = (phase + (now - last) / 1400f) % 1f
                last = now
            }
        }
    }

    Box(modifier.fillMaxWidth().height(56.dp).zIndex(1f)) {
        Canvas(
            Modifier
                .fillMaxSize()
                .systemGestureExclusion()
                .semantics {
                    contentDescription = "Seek bar"
                    progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
                    setProgress { target -> latestSeek(target.coerceIn(0f, 1f)); true }
                }
                .pointerInput(trackKey) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!canSeek) return@awaitEachGesture
                        down.consume()
                        pressed = true
                        var moved = false
                        var released = false
                        var value = latestProgress
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    // A gesture the system took away arrives already consumed: don't seek.
                                    released = !change.isConsumed
                                    change.consume()
                                    break
                                }
                                var dx = change.positionChange().x
                                if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                    moved = true
                                    value = latestProgress
                                    dx = change.position.x - down.position.x
                                    dragValue = value
                                    dragging = true
                                    speed = ScrubSpeed.FULL
                                    latestHaptics.tick()
                                }
                                if (moved) {
                                    val away = abs(change.position.y - down.position.y) / density
                                    val newSpeed = if (Prefs.fineScrub.value) ScrubSpeed.at(away) else ScrubSpeed.FULL
                                    if (newSpeed != speed) {
                                        speed = newSpeed
                                        latestHaptics.tick()
                                    }
                                    val before = value
                                    value = (value + dx / this@pointerInput.size.width * newSpeed.factor).coerceIn(0f, 1f)
                                    if ((value == 0f || value == 1f) && value != before) latestHaptics.tick()
                                    dragValue = value
                                    latestPreview(value)
                                }
                                change.consume()
                            }
                            if (released) {
                                if (moved) {
                                    latestSeek(value)
                                } else if (Prefs.tapToSeek.value) {
                                    latestHaptics.tick()
                                    latestSeek((down.position.x / this@pointerInput.size.width).coerceIn(0f, 1f))
                                }
                            }
                        } finally {
                            pressed = false
                            dragging = false
                            latestPreview(-1f)
                        }
                    }
                }
        ) {
            val t = thickness.toPx()
            val cy = this.size.height / 2f
            val start = t / 2f
            val end = this.size.width - t / 2f
            val head = start + (end - start) * shown
            drawLine(trackColor, Offset(start, cy), Offset(end, cy), strokeWidth = t, cap = StrokeCap.Round)
            if (shown > 0f) {
                if (waveHeight > 0.01f) {
                    val line = t * 0.72f
                    val amplitude = 3.5.dp.toPx() * waveHeight
                    val length = 34.dp.toPx()
                    val step = 2.dp.toPx()
                    val path = Path()
                    var x = start
                    path.moveTo(x, cy + amplitude * sin(2 * PI * (x / length - phase)).toFloat())
                    while (x < head) {
                        x = minOf(x + step, head)
                        // The wave settles flat as it reaches the playhead.
                        val settle = ((head - x) / length).coerceIn(0f, 1f)
                        path.lineTo(x, cy + amplitude * settle * sin(2 * PI * (x / length - phase)).toFloat())
                    }
                    drawPath(path, color, style = Stroke(width = line, cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else {
                    drawLine(color, Offset(start, cy), Offset(head, cy), strokeWidth = t, cap = StrokeCap.Round)
                }
            }
            // Playhead: always visible so there's something to grab.
            val headHalf = maxOf(t * 0.85f, 10.dp.toPx())
            drawLine(Color.White, Offset(head, cy - headHalf), Offset(head, cy + headHalf), strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
        }

        // Large time readout while dragging, floating above the bar.
        if (dragging) {
            Column(
                Modifier.align(Alignment.TopCenter).wrapContentSize(Alignment.BottomCenter, unbounded = true).offset(y = (-62).dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(LiquidColors.Elevated)
                    .padding(horizontal = 22.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    formatTime((dragValue * durationMs).toLong()),
                    color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold
                )
                Text(
                    if (Prefs.fineScrub.value) speed.label else "Release to jump",
                    color = LiquidColors.Muted, style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}
