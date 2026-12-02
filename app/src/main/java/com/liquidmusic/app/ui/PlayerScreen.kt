package com.liquidmusic.app.ui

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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.liquidmusic.app.data.*
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.CancellationException
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(onCollapse: () -> Unit) {
    val context = LocalContext.current
    val current = AppState.current
    val tint = rememberCoverColor(current?.thumbnail, fallback = LiquidColors.Elevated)
    var sheetTab by remember { mutableStateOf<Int?>(null) }
    var seekValue by remember { mutableFloatStateOf(-1f) }
    var sleepMenu by remember { mutableStateOf(false) }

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
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCollapse, modifier = Modifier.offset(x = (-12).dp)) {
                    Icon(Icons.Default.KeyboardArrowDown, "Close player", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.weight(1f))
                Text("${AppState.currentIndex + 1} of ${AppState.queue.size}", color = LiquidColors.OnPrimaryText.copy(alpha = 0.7f), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { sleepMenu = true }) {
                        if (AppState.sleepRemainingSec > 0) {
                            Text(formatTime(AppState.sleepRemainingSec * 1000L), color = AppState.accentColor, style = MaterialTheme.typography.labelSmall)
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
                    IconButton(onClick = { AppState.openSheet(current) }, modifier = Modifier.offset(x = 12.dp)) {
                        Icon(Icons.Default.MoreVert, "More", tint = Color.White)
                    }
                }
            }

            if (current == null) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text("Nothing playing", color = LiquidColors.Muted)
                }
                return@Column
            }

            // ---- Artwork (swipe for next / previous) ----
            Spacer(Modifier.weight(0.6f))
            var dragX by remember { mutableFloatStateOf(0f) }
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .graphicsLayer {
                        translationX = dragX * 0.6f
                        alpha = 1f - (abs(dragX) / 1400f).coerceAtMost(0.5f)
                    }
                    .pointerInput(Unit) {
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
                    CoverFill(t.thumbnail, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)), iconSize = 96.dp)
                }
            }
            Spacer(Modifier.weight(0.6f))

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
                            modifier = Modifier.basicMarquee()
                        )
                        Text(t.artist, color = LiquidColors.OnPrimaryText.copy(alpha = 0.7f), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                LikeButton(AppState.isLiked(current), onToggle = { AppState.toggleLike(context, current) }, size = 28.dp)
            }
            val status = AppState.playError
            if (status != null) Text(status, color = LiquidColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())

            // ---- Seek bar ----
            Spacer(Modifier.height(8.dp))
            LiquidScrubber(
                progress = AppState.progress,
                onSeekPreview = { seekValue = it },
                onSeek = { AppState.seekTo(it); seekValue = -1f },
                color = AppState.accentColor,
                trackColor = Color.White.copy(alpha = 0.16f)
            )
            Row(Modifier.fillMaxWidth()) {
                Text(
                    formatTime(if (seekValue >= 0f) (seekValue * AppState.durationMs).toLong() else AppState.positionMs),
                    color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium
                )
                Spacer(Modifier.weight(1f))
                Text(formatTime(AppState.durationMs), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
            }

            // ---- Transport ----
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = AppState::toggleShuffle) {
                    Icon(Icons.Default.Shuffle, "Shuffle", tint = if (AppState.shuffle) AppState.accentColor else Color.White)
                }
                IconButton(onClick = AppState::prev, modifier = Modifier.size(60.dp)) {
                    Icon(Icons.Default.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(44.dp))
                }
                Box(
                    Modifier.size(78.dp).pressable(pressedScale = 0.88f, onClick = AppState::toggle)
                        .clip(RoundedCornerShape(26.dp)).background(AppState.accentColor),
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
                        tint = if (AppState.repeatMode != Player.REPEAT_MODE_OFF) AppState.accentColor else Color.White
                    )
                }
            }
            Spacer(Modifier.weight(0.4f))

            // ---- Bottom tabs ----
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("Up next", Icons.Default.QueueMusic, 0),
                    Triple("Lyrics", Icons.Default.Subject, 1),
                    Triple("Related", Icons.Default.Recommend, 2)
                ).forEach { (label, icon, i) ->
                    ActionPill(icon, label, onClick = { sheetTab = i }, modifier = Modifier.weight(1f))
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

/** Songs related to the one playing, from YouTube. */
@Composable
private fun RelatedList(track: Track) {
    var related by remember(track.url) { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(track.url) {
        related = try {
            Extractor.getRelated(track.url, track.artist, track.title)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    val list = related
    when {
        list == null -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) }
        list.isEmpty() -> Text("No related songs found", color = LiquidColors.Muted, modifier = Modifier.padding(24.dp))
        else -> LazyColumn {
            item {
                TextButton(onClick = { AppState.addAllToQueue(list) }, modifier = Modifier.padding(start = 8.dp)) {
                    Icon(Icons.Default.QueueMusic, null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Add all to queue", color = Color.White)
                }
            }
            itemsIndexed(list) { _, t -> SongRow(t, onClick = { AppState.playNow(t) }) }
        }
    }
}

@Composable
fun LyricsPanel(track: Track) {
    var lyrics by remember(track.url) { mutableStateOf<Lyrics.Result?>(null) }
    var loading by remember(track.url) { mutableStateOf(true) }
    LaunchedEffect(track.url) {
        loading = true
        lyrics = try { Lyrics.fetch(track) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        loading = false
    }
    val result = lyrics
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            loading -> CircularProgressIndicator(color = Color.White)
            result == null || result.isEmpty -> Text("No lyrics found for this song", color = LiquidColors.Muted)
            result.synced.isNotEmpty() -> SyncedLyrics(result.synced)
            else -> Text(
                result.plain.orEmpty(),
                color = Color.White,
                fontSize = 18.sp,
                lineHeight = 28.sp,
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)
            )
        }
    }
}

@Composable
private fun SyncedLyrics(lines: List<Lyrics.Line>) {
    val listState = rememberLazyListState()
    val position = AppState.positionMs
    val active = remember(position, lines) { lines.indexOfLast { it.timeMs <= position + 300 } }
    LaunchedEffect(active) {
        if (active >= 0) listState.animateScrollToItem((active - 2).coerceAtLeast(0))
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp)) {
        itemsIndexed(lines) { i, line ->
            Text(
                line.text.ifBlank { "♪" },
                color = when {
                    i == active -> Color.White
                    else -> Color.White.copy(alpha = 0.4f)
                },
                fontSize = 22.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { if (AppState.durationMs > 0) AppState.seekTo(line.timeMs.toFloat() / AppState.durationMs) }
                    .padding(vertical = 8.dp)
            )
        }
    }
}
