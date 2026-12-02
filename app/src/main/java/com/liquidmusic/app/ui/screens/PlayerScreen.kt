package com.liquidmusic.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.components.*
import com.liquidmusic.app.ui.sheets.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(onCollapse: () -> Unit) {
    val context = LocalContext.current
    val current = AppState.current
    val artTint = rememberCoverColor(current?.thumbnail, fallback = LiquidColors.Elevated)
    val tint = if (Settings.artColors) artTint else LiquidColors.Elevated
    var sheetTab by remember { mutableStateOf(if (Settings.lyricsOnOpen) 1 else null) }
    var seekValue by remember { mutableFloatStateOf(-1f) }
    var sleepMenu by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    LaunchedEffect(current?.url) { seekValue = -1f }

    val keepOn = Prefs.keepScreenOn.value && AppState.showPauseButton
    val view = LocalView.current
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(LiquidColors.Base)
            .background(Brush.verticalGradient(listOf(tint, lerp(tint, LiquidColors.Base, 0.6f), LiquidColors.Base)))
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ---- Top bar ----
            // The counter is centred on the screen, whatever sits to its left and right.
            Box(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                IconButton(onClick = onCollapse, modifier = Modifier.align(Alignment.CenterStart).offset(x = (-12).dp)) {
                    Icon(Icons.Default.KeyboardArrowDown, "Close player", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                val style = Prefs.counter.value
                if (style != CounterStyle.HIDDEN && current != null) {
                    val left = (AppState.queue.size - AppState.playPosition).coerceAtLeast(0)
                    Text(
                        when {
                            style == CounterStyle.POSITION -> "${AppState.playPosition} of ${AppState.queue.size}"
                            left == 0 -> "Last song"
                            else -> "$left left"
                        },
                        color = LiquidColors.OnPrimaryText.copy(alpha = 0.7f),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(50))
                            .clickable(onClickLabel = "Open the queue") { sheetTab = 0 }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
                Row(Modifier.align(Alignment.CenterEnd).offset(x = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        IconButton(onClick = { sleepMenu = true }) {
                            if (AppState.sleepRemainingSec > 0) {
                                Text(formatTime(AppState.sleepRemainingSec * 1000L), color = Settings.accent, style = MaterialTheme.typography.labelSmall)
                            } else {
                                Icon(Icons.Default.Bedtime, "Sleep timer", tint = Color.White)
                            }
                        }
                        DropdownMenu(expanded = sleepMenu, onDismissRequest = { sleepMenu = false }) {
                            Text("Sleep timer", color = LiquidColors.Muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                            listOf(15, 30, 45, 60).forEach { m ->
                                DropdownMenuItem(text = { Text("$m minutes") }, onClick = { AppState.setSleepTimer(context, m); sleepMenu = false })
                            }
                            DropdownMenuItem(text = { Text("End of this song") }, onClick = { AppState.sleepAtEndOfTrack(context); sleepMenu = false })
                            if (AppState.sleepRemainingSec > 0) {
                                DropdownMenuItem(text = { Text("Turn off") }, onClick = { AppState.setSleepTimer(context, 0); sleepMenu = false })
                            }
                        }
                    }
                    if (current != null) {
                        IconButton(onClick = { AppState.openSheet(current) }) {
                            Icon(Icons.Default.MoreVert, "More", tint = Color.White)
                        }
                    }
                }
            }

            if (current == null) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text("Nothing playing", color = LiquidColors.Muted)
                }
                return@Column
            }

            // ---- Artwork (swipe for next / previous, double tap to skip within the song) ----
            var dragX by remember { mutableFloatStateOf(0f) }
            val swipe = if (!Prefs.swipeArt.value) Modifier else Modifier.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        when {
                            dragX > 180f -> AppState.prev()
                            dragX < -180f -> AppState.next()
                        }
                        dragX = 0f
                    },
                    onDragCancel = { dragX = 0f }
                ) { _, amount -> dragX += amount }
            }
            val doubleTap = if (!Prefs.doubleTapSeek.value) Modifier else Modifier.pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { pos ->
                    val step = Prefs.skipSeconds.value * 1000L
                    AppState.seekBy(if (pos.x < size.width / 2) -step else step)
                    haptics.tick()
                })
            }
            // Takes whatever height is left over, so the controls never get pushed off small screens.
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .size(minOf(maxWidth, maxHeight))
                        .graphicsLayer {
                            translationX = dragX * 0.6f
                            alpha = 1f - (abs(dragX) / 1400f).coerceAtMost(0.5f)
                        }
                        .then(doubleTap)
                        .then(swipe)
                ) {
                    // New song → crossfade + zoom; paused → artwork eases back a little.
                    val playingScale by animateFloatAsState(
                        if (AppState.isPlaying || AppState.buffering) 1f else 0.88f,
                        spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow),
                        label = "coverScale"
                    )
                    AnimatedContent(
                        targetState = current,
                        contentKey = { it.url },
                        transitionSpec = {
                            (fadeIn(tween(350)) + scaleIn(tween(350), initialScale = 0.9f)) togetherWith
                                (fadeOut(tween(250)) + scaleOut(tween(250), targetScale = 1.05f))
                        },
                        label = "cover",
                        modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = playingScale; scaleY = playingScale }
                    ) { t ->
                        CoverFill(t.thumbnail, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp * Prefs.corners.value.factor)), iconSize = 96.dp)
                    }
                }
            }

            // ---- Title + like ----
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(
                    targetState = current,
                    contentKey = { it.url },
                    transitionSpec = {
                        (slideInVertically(tween(300)) { it / 2 } + fadeIn(tween(300))) togetherWith
                            (slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(200)))
                    },
                    label = "title",
                    modifier = Modifier.weight(1f)
                ) { t ->
                    Column {
                        Text(
                            t.title,
                            color = LiquidColors.OnPrimaryText,
                            style = MaterialTheme.typography.headlineSmall,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (Prefs.marquee.value) Modifier.basicMarquee() else Modifier
                        )
                        Text(t.artist, color = LiquidColors.OnPrimaryText.copy(alpha = 0.7f), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                LikeButton(AppState.isLiked(current), onToggle = { AppState.toggleLike(context, current) }, size = 28.dp)
            }
            val status = AppState.playError
            if (status != null) Text(status, color = LiquidColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())

            // ---- Seek bar ----
            LiquidScrubber(
                trackKey = current.url,
                progress = AppState.progress,
                durationMs = AppState.durationMs,
                playing = AppState.isPlaying,
                onSeekPreview = { seekValue = it },
                onSeek = { AppState.seekTo(it) },
                color = Settings.accent,
                trackColor = Color.White.copy(alpha = 0.16f)
            )
            Box(Modifier.fillMaxWidth().height(34.dp)) {
                val shownMs = if (seekValue >= 0f) (seekValue * AppState.durationMs).toLong() else AppState.positionMs
                val timeColor = Color.White.copy(alpha = 0.75f)
                Text(
                    formatTime(shownMs),
                    color = timeColor, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                if (Prefs.skipButtons.value) Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val seconds = Prefs.skipSeconds.value
                    SkipPill("−$seconds s", "Back $seconds seconds") { haptics.tick(); AppState.seekBy(-seconds * 1000L) }
                    SkipPill("+$seconds s", "Forward $seconds seconds") { haptics.tick(); AppState.seekBy(seconds * 1000L) }
                }
                Text(
                    if (Prefs.showRemaining.value) "−" + formatTime((AppState.durationMs - shownMs).coerceAtLeast(0L))
                    else formatTime(AppState.durationMs),
                    color = timeColor, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .clickable(onClickLabel = "Switch between total and remaining time") {
                            Prefs.showRemaining.set(context, !Prefs.showRemaining.value)
                        }
                        .padding(vertical = 6.dp)
                )
            }
            if (Settings.statsOverlay) {
                Text(
                    "${AppState.streamInfo ?: "No stream info yet"} · buffer ${AppState.bufferedMs / 1000}s",
                    color = Color.White.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // ---- Transport ----
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = AppState::toggleShuffle) {
                    Icon(Icons.Default.Shuffle, "Shuffle", tint = if (AppState.shuffle) Settings.accent else Color.White)
                }
                IconButton(onClick = AppState::prev, modifier = Modifier.size(60.dp)) {
                    Icon(Icons.Default.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(44.dp))
                }
                Box(
                    Modifier.size(78.dp).pressable(pressedScale = 0.88f, onClick = AppState::toggle)
                        .clip(RoundedCornerShape(26.dp)).background(Settings.accent),
                    contentAlignment = Alignment.Center
                ) {
                    if (AppState.buffering) CircularProgressIndicator(Modifier.size(40.dp), color = LiquidColors.Base.copy(alpha = 0.35f), strokeWidth = 3.dp)
                    PlayPauseIcon(AppState.showPauseButton, tint = LiquidColors.Base, size = 40.dp)
                }
                IconButton(onClick = AppState::next, modifier = Modifier.size(60.dp)) {
                    Icon(Icons.Default.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(44.dp))
                }
                IconButton(onClick = AppState::cycleRepeat) {
                    Icon(
                        if (AppState.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        "Repeat",
                        tint = if (AppState.repeatMode != Player.REPEAT_MODE_OFF) Settings.accent else Color.White
                    )
                }
            }
            Spacer(Modifier.height(24.dp))

            // ---- Bottom tabs ----
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("Up next", Icons.Default.QueueMusic, 0),
                    Triple("Lyrics", Icons.Default.Subject, 1),
                    Triple("Related", Icons.Default.Recommend, 2)
                ).forEach { (label, icon, i) ->
                    ActionPill(icon, label, onClick = { sheetTab = i }, modifier = Modifier.weight(1f), compact = true)
                }
            }
        }
    }

    sheetTab?.let { tab ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheetTab = null },
            sheetState = sheetState,
            containerColor = LiquidColors.Elevated,
            dragHandle = { BottomSheetDefaults.DragHandle(color = LiquidColors.Muted) }
        ) {
            Column(Modifier.fillMaxHeight(0.85f)) {
                TabRow(
                    selectedTabIndex = tab,
                    containerColor = Color.Transparent,
                    contentColor = Color.White,
                    divider = { HorizontalDivider(color = LiquidColors.SoftBorder) }
                ) {
                    listOf("Up next", "Lyrics", "Related").forEachIndexed { i, label ->
                        Tab(selected = tab == i, onClick = { sheetTab = i }, text = { Text(label, fontWeight = FontWeight.SemiBold) })
                    }
                }
                when (tab) {
                    0 -> QueueList()
                    1 -> current?.let { LyricsPanel(it) }
                    else -> current?.let { RelatedList(it) }
                }
            }
        }
    }
}

@Composable
private fun SkipPill(label: String, description: String, onClick: () -> Unit) {
    Text(
        label,
        color = Color.White,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(onClickLabel = description, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
            .semantics { contentDescription = description }
    )
}
