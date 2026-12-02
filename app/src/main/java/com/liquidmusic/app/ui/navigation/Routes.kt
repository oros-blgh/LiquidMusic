package com.liquidmusic.app.ui.navigation

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.vector.ImageVector

/** Every screen's route. */
object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val PLAYER = "player"
    const val SETTINGS = "settings"
    const val ADVANCED_SETTINGS = "settings/advanced"
    const val MOODS = "settings/moods"

    /** A list of songs: a YouTube playlist, your playlist, Liked, Downloaded, an artist or history. */
    const val COLLECTION = "collection/{kind}?id={id}"
    const val SONG_PICKER = "pick/{playlistId}"

    fun collection(kind: String, id: String? = null) =
        "collection/$kind" + (id?.let { "?id=" + Uri.encode(it) } ?: "")

    fun songPicker(playlistId: Long) = "pick/$playlistId"

    /** Full-screen pages that slide up from the bottom and hide the dock. */
    fun isOverlay(route: String?) = route == PLAYER || route == SONG_PICKER

    /** Pages where the bottom dock and mini player are shown. */
    fun showsDock(route: String?) = Tab.of(route) != null || route == COLLECTION
}

/** The three tabs in the bottom dock. */
enum class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME(Routes.HOME, "Home", Icons.Outlined.Home, Icons.Filled.Home),
    SEARCH(Routes.SEARCH, "Search", Icons.Outlined.Search, Icons.Filled.Search),
    LIBRARY(Routes.LIBRARY, "Library", Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic);

    companion object {
        fun of(route: String?): Tab? = entries.firstOrNull { it.route == route }
    }
}
