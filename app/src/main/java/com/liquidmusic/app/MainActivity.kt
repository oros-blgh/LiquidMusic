package com.liquidmusic.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.border
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Extractor
import com.liquidmusic.app.ui.*
import com.liquidmusic.app.ui.theme.LiquidColors
import com.liquidmusic.app.ui.theme.LiquidMusicTheme
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_PLAYER = "open_player"
    }

    private var openPlayerRequest by mutableStateOf(false)
    private var openSearchRequest by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AppState.loadPrefs(this)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            LiquidMusicTheme {
                LiquidRoot(
                    openPlayer = openPlayerRequest,
                    openSearch = openSearchRequest,
                    onRequestsHandled = { openPlayerRequest = false; openSearchRequest = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        AppState.connect(this)
    }

    override fun onStop() {
        AppState.disconnect()
        super.onStop()
    }

    /** Opens the player from the notification/widget, or a YouTube link shared/opened into the app. */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) openPlayerRequest = true
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return
        val url = Extractor.extractUrl(text) ?: text.takeIf { Extractor.isLink(it) } ?: return
        AppState.pendingQuery = url
        openSearchRequest = true
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val TABS = listOf(
    Tab("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab("search", "Search", Icons.Filled.Search, Icons.Filled.Search),
    Tab("library", "Library", Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic)
)

@Composable
private fun LiquidRoot(openPlayer: Boolean, openSearch: Boolean, onRequestsHandled: () -> Unit) {
    val context = LocalContext.current
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val onPlayer = route == "player"
    val snackbar = remember { SnackbarHostState() }

    fun openPlayerScreen() = nav.navigate("player") { launchSingleTop = true }
    fun openCollection(kind: String, id: String?) {
        if (kind == "library") nav.navigateToTab("library")
        else nav.navigate("collection/$kind" + (id?.let { "?id=" + Uri.encode(it) } ?: ""))
    }

    // Ask for the notification permission once (Android 13+), so playback controls show up.
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val prefs = AppState.prefs(context)
        if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean(AppState.KEY_PERMS_ASKED, false) &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            prefs.edit().putBoolean(AppState.KEY_PERMS_ASKED, true).apply()
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(openPlayer, openSearch) {
        if (openPlayer) openPlayerScreen()
        else if (openSearch) nav.navigateToTab("search")
        if (openPlayer || openSearch) onRequestsHandled()
    }

    LaunchedEffect(AppState.message) {
        val msg = AppState.message ?: return@LaunchedEffect
        snackbar.currentSnackbarData?.dismiss()
        snackbar.showSnackbar(msg)
    }

    Scaffold(
        containerColor = LiquidColors.Base,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            AnimatedVisibility(
                visible = !onPlayer,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                Column(Modifier.background(LiquidColors.Base)) {
                    AnimatedVisibility(
                        visible = AppState.current != null && !AppState.miniPlayerDismissed,
                        enter = slideInVertically(spring(dampingRatio = 0.75f)) { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut()
                    ) {
                        MiniPlayer(onOpen = ::openPlayerScreen)
                    }
                    LiquidDock(current = backStack?.destination?.route, onSelect = { nav.navigateToTab(it) })
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.padding(padding),
            enterTransition = { fadeIn(tween(220)) },
            exitTransition = { fadeOut(tween(180)) }
        ) {
            composable("home") {
                HomeScreen(
                    onOpenCollection = ::openCollection,
                    onOpenSettings = { nav.navigate("settings") },
                    onOpenSearch = { nav.navigateToTab("search") }
                )
            }
            composable("search") { SearchScreen(onOpenCollection = ::openCollection) }
            composable("library") {
                LibraryScreen(onOpenCollection = ::openCollection, onOpenSettings = { nav.navigate("settings") })
            }
            composable(
                "settings",
                enterTransition = { pushIn() }, exitTransition = { pushOut() },
                popEnterTransition = { popIn() }, popExitTransition = { popOut() }
            ) { SettingsScreen(onBack = { nav.popBackStack() }) }
            composable(
                "pick/{playlistId}",
                arguments = listOf(navArgument("playlistId") { type = NavType.LongType }),
                enterTransition = { slideInVertically(tween(320)) { it } + fadeIn() },
                popExitTransition = { slideOutVertically(tween(260)) { it } + fadeOut() }
            ) { entry ->
                SongPickerScreen(
                    playlistId = entry.arguments?.getLong("playlistId") ?: -1L,
                    onDone = { nav.popBackStack() },
                    onSearchOnline = { nav.popBackStack(); nav.navigateToTab("search") }
                )
            }
            composable(
                "collection/{kind}?id={id}",
                arguments = listOf(
                    navArgument("kind") { type = NavType.StringType },
                    navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null }
                ),
                enterTransition = { pushIn() }, exitTransition = { pushOut() },
                popEnterTransition = { popIn() }, popExitTransition = { popOut() }
            ) { entry ->
                CollectionScreen(
                    kind = entry.arguments?.getString("kind") ?: "",
                    id = entry.arguments?.getString("id"),
                    onBack = { nav.popBackStack() },
                    onSearch = { q -> AppState.pendingQuery = q; nav.navigateToTab("search") },
                    onAddSongs = { pid -> nav.navigate("pick/$pid") },
                    onOpenPlaylist = { pid -> nav.navigate("collection/playlist?id=$pid") }
                )
            }
            composable(
                "player",
                enterTransition = { slideInVertically(tween(320)) { it } },
                exitTransition = { fadeOut(tween(200)) },
                popEnterTransition = { fadeIn(tween(200)) },
                popExitTransition = { slideOutVertically(tween(280)) { it } }
            ) {
                PlayerScreen(onCollapse = { nav.popBackStack() })
            }
        }
    }

    AppState.createPlaylistRequest?.let { songs ->
        CreatePlaylistSheet(
            songs = songs,
            onDismiss = { AppState.createPlaylistRequest = null },
            onCreated = { id, name ->
                AppState.createPlaylistRequest = null
                AppState.toast(if (songs.isEmpty()) "Created “$name” — now add some songs" else "Created “$name”")
                nav.navigate("collection/playlist?id=$id")
                if (songs.isEmpty()) nav.navigate("pick/$id")
            }
        )
    }
    AppState.addToPlaylistRequest?.let { songs ->
        AddToPlaylistSheet(
            songs = songs,
            onDismiss = { AppState.addToPlaylistRequest = null },
            onNewPlaylist = {
                AppState.addToPlaylistRequest = null
                AppState.createPlaylist(songs)
            }
        )
    }

    AppState.sheet?.let { request ->
        TrackActionsSheet(
            request = request,
            onDismiss = { AppState.sheet = null },
            onSearchArtist = { artist ->
                AppState.pendingQuery = artist
                nav.navigateToTab("search")
            }
        )
    }
}

// Detail screens slide in from the right and back out; the screen underneath drifts slightly.
private fun AnimatedContentTransitionScope<*>.pushIn() = slideInHorizontally(tween(300)) { it } + fadeIn(tween(300))
private fun AnimatedContentTransitionScope<*>.pushOut() = slideOutHorizontally(tween(300)) { -it / 4 } + fadeOut(tween(300))
private fun AnimatedContentTransitionScope<*>.popIn() = slideInHorizontally(tween(300)) { -it / 4 } + fadeIn(tween(300))
private fun AnimatedContentTransitionScope<*>.popOut() = slideOutHorizontally(tween(300)) { it } + fadeOut(tween(250))

/**
 * Bottom dock. The selected tab becomes a filled accent pill carrying its label;
 * on switch the pill's width flows from one tab to the next.
 */
@Composable
private fun LiquidDock(current: String?, onSelect: (String) -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
            .fillMaxWidth()
            .height(60.dp)
            .clip(shape)
            .background(LiquidColors.Elevated)
            .border(1.dp, LiquidColors.SoftBorder, shape)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TABS.forEach { tab ->
            val selected = current == tab.route
            val weight by animateFloatAsState(
                if (selected) 1.7f else 1f,
                spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                label = "dockWeight"
            )
            val bg by animateColorAsState(if (selected) AppState.accentColor else Color.Transparent, label = "dockBg")
            val fg by animateColorAsState(if (selected) LiquidColors.Base else LiquidColors.Muted, label = "dockFg")
            Row(
                Modifier
                    .weight(weight)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    .background(bg)
                    .clickable { onSelect(tab.route) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(if (selected) tab.selectedIcon else tab.icon, tab.label, tint = fg, modifier = Modifier.size(22.dp))
                AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally()
                ) {
                    Text(
                        tab.label,
                        color = fg,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Floating mini player. Tap / swipe up opens the full player; sideways swipes skip;
 * swipe down dismisses. The card is inset from the screen edges so it reads as its
 * own surface, tinted by the current song's artwork palette.
 */
@Composable
private fun MiniPlayer(onOpen: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val track = AppState.current ?: return
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val tint = rememberCoverColor(track.thumbnail, fallback = LiquidColors.Elevated)
    // Deeper blend than before so the mini player actually feels different between songs.
    val background = lerp(com.liquidmusic.app.ui.theme.LiquidColors.Elevated, tint, 0.6f)
    val smoothProgress by animateFloatAsState(AppState.progress, tween(500), label = "miniProgress")
    val subtle = Color.White.copy(alpha = 0.75f)

    Box(
        Modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .fillMaxWidth()
            .graphicsLayer {
                translationX = dragX * 0.4f
                translationY = (dragY * 0.5f).coerceAtLeast(0f)
            }
            .clip(RoundedCornerShape(18.dp))
            .background(background)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        when {
                            dragY < -60f && abs(dragY) > abs(dragX) -> onOpen()
                            dragY > 120f && abs(dragY) > abs(dragX) -> AppState.close()
                            dragX < -140f -> AppState.next()
                            dragX > 140f -> AppState.prev()
                        }
                        dragX = 0f; dragY = 0f
                    },
                    onDragCancel = { dragX = 0f; dragY = 0f }
                ) { _, amount -> dragX += amount.x; dragY += amount.y }
            }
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
                    Cover(t.thumbnail, 48.dp, corner = 4.dp)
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
            LikeButton(AppState.isLiked(track), onToggle = { AppState.toggleLike(context, track) }, size = 22.dp, idleTint = subtle)
            Box(contentAlignment = Alignment.Center) {
                if (AppState.buffering) CircularProgressIndicator(Modifier.size(40.dp), color = Color.White.copy(alpha = 0.5f), strokeWidth = 2.dp)
                IconButton(onClick = AppState::toggle) {
                    PlayPauseIcon(AppState.showPauseButton, tint = Color.White, size = 30.dp)
                }
            }
            IconButton(onClick = AppState::next) {
                Icon(Icons.Filled.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }
        // Hairline progress bar flush with the card's bottom edge.
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.18f)))
        Box(
            Modifier.align(Alignment.BottomStart).fillMaxWidth(smoothProgress).height(2.dp).background(Color.White)
        )
    }
}
