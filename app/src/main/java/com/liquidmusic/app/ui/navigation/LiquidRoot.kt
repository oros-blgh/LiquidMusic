package com.liquidmusic.app.ui.navigation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.ui.screens.CollectionScreen
import com.liquidmusic.app.ui.screens.HomeScreen
import com.liquidmusic.app.ui.screens.LibraryScreen
import com.liquidmusic.app.ui.screens.PlayerScreen
import com.liquidmusic.app.ui.screens.SearchScreen
import com.liquidmusic.app.ui.screens.SongPickerScreen
import com.liquidmusic.app.ui.screens.settings.AdvancedSettingsScreen
import com.liquidmusic.app.ui.screens.settings.MoodsScreen
import com.liquidmusic.app.ui.screens.settings.SettingsScreen
import com.liquidmusic.app.ui.sheets.AddToPlaylistSheet
import com.liquidmusic.app.ui.sheets.CreatePlaylistSheet
import com.liquidmusic.app.ui.sheets.TrackActionsSheet
import com.liquidmusic.app.ui.theme.LiquidColors

/**
 * The app shell: screens, the bottom dock with the mini player, snackbars and
 * the sheets that can open from anywhere (song menu, playlist sheets).
 *
 * [openPlayer] / [openSearch] are one-shot requests from the activity
 * (notification tap, shared link); [onRequestsHandled] clears them.
 */
@Composable
fun LiquidRoot(openPlayer: Boolean, openSearch: Boolean, onRequestsHandled: () -> Unit) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val snackbar = remember { SnackbarHostState() }

    // The dock keeps highlighting the tab you came from while you're on a playlist page.
    var activeTab by rememberSaveable { mutableStateOf(Settings.startScreen.route) }
    LaunchedEffect(route) { Tab.of(route)?.let { activeTab = it.route } }

    fun openCollection(kind: String, id: String?) {
        if (kind == "library") nav.navigateToTab(Tab.LIBRARY) else nav.navigate(Routes.collection(kind, id))
    }
    fun searchFor(text: String) {
        AppState.pendingQuery = text
        nav.navigateToTab(Tab.SEARCH)
    }

    AskForNotificationPermissionOnce()

    LaunchedEffect(openPlayer, openSearch) {
        if (openPlayer) nav.navigate(Routes.PLAYER) { launchSingleTop = true }
        else if (openSearch) nav.navigateToTab(Tab.SEARCH)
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
                visible = Routes.showsDock(route),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                Column {
                    AnimatedVisibility(
                        visible = AppState.current != null && !AppState.miniPlayerDismissed,
                        enter = slideInVertically(spring(dampingRatio = 0.75f)) { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut()
                    ) {
                        MiniPlayer(onOpen = { nav.navigate(Routes.PLAYER) { launchSingleTop = true } })
                    }
                    LiquidDock(
                        selected = Tab.of(activeTab) ?: Tab.HOME,
                        onSelect = { nav.navigateToTab(it) }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Settings.startScreen.route,
            modifier = Modifier.padding(padding),
            enterTransition = { enter() },
            exitTransition = { exit() },
            popEnterTransition = { popEnter() },
            popExitTransition = { popExit() }
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenCollection = ::openCollection,
                    onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                    onOpenSearch = { nav.navigateToTab(Tab.SEARCH) }
                )
            }
            composable(Routes.SEARCH) { SearchScreen(onOpenCollection = ::openCollection) }
            composable(Routes.LIBRARY) {
                LibraryScreen(onOpenCollection = ::openCollection, onOpenSettings = { nav.navigate(Routes.SETTINGS) })
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onBack = { nav.popBackStack() },
                    onOpenAdvanced = { nav.navigate(Routes.ADVANCED_SETTINGS) },
                    onOpenMoods = { nav.navigate(Routes.MOODS) }
                )
            }
            composable(Routes.ADVANCED_SETTINGS) {
                AdvancedSettingsScreen(onBack = { nav.popBackStack() }, onOpenMoods = { nav.navigate(Routes.MOODS) })
            }
            composable(Routes.MOODS) { MoodsScreen(onBack = { nav.popBackStack() }) }
            composable(
                Routes.COLLECTION,
                arguments = listOf(
                    navArgument("kind") { type = NavType.StringType },
                    navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null }
                )
            ) { entry ->
                CollectionScreen(
                    kind = entry.arguments?.getString("kind") ?: "",
                    id = entry.arguments?.getString("id"),
                    onBack = { nav.popBackStack() },
                    onSearch = ::searchFor,
                    onAddSongs = { id -> nav.navigate(Routes.songPicker(id)) },
                    onOpenPlaylist = { id -> nav.navigate(Routes.collection("playlist", id.toString())) }
                )
            }
            composable(
                Routes.SONG_PICKER,
                arguments = listOf(navArgument("playlistId") { type = NavType.LongType })
            ) { entry ->
                SongPickerScreen(
                    playlistId = entry.arguments?.getLong("playlistId") ?: -1L,
                    onDone = { nav.popBackStack() },
                    onSearchOnline = {
                        nav.popBackStack()
                        nav.navigateToTab(Tab.SEARCH)
                    }
                )
            }
            composable(Routes.PLAYER) { PlayerScreen(onCollapse = { nav.popBackStack() }) }
        }
    }

    GlobalSheets(
        onPlaylistCreated = { id, emptyPlaylist ->
            nav.navigate(Routes.collection("playlist", id.toString()))
            if (emptyPlaylist) nav.navigate(Routes.songPicker(id))
        },
        onSearchArtist = ::searchFor
    )
}

/** Sheets that any screen can open through AppState. */
@Composable
private fun GlobalSheets(onPlaylistCreated: (id: Long, emptyPlaylist: Boolean) -> Unit, onSearchArtist: (String) -> Unit) {
    AppState.createPlaylistRequest?.let { songs ->
        CreatePlaylistSheet(
            songs = songs,
            onDismiss = { AppState.createPlaylistRequest = null },
            onCreated = { id, name ->
                AppState.createPlaylistRequest = null
                AppState.toast(if (songs.isEmpty()) "Created “$name”. Now add some songs." else "Created “$name”")
                onPlaylistCreated(id, songs.isEmpty())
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
            onSearchArtist = onSearchArtist
        )
    }
}

/** Android 13+ needs permission to show the playback notification. Asked once. */
@Composable
private fun AskForNotificationPermissionOnce() {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        val prefs = Settings.prefs(context)
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted && !prefs.getBoolean(AppState.Key.PERMISSIONS_ASKED, false)) {
            prefs.edit().putBoolean(AppState.Key.PERMISSIONS_ASKED, true).apply()
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** Goes to a tab, keeping each tab's own back stack and scroll position. */
private fun NavHostController.navigateToTab(tab: Tab) {
    navigate(tab.route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

