package com.liquidmusic.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.navigation.NavBackStackEntry
import com.liquidmusic.app.data.Settings

/*
 * Screen transitions.
 *
 * - Between tabs: a short slide in the direction of the tab you picked.
 * - Into a detail page (playlist, settings): it slides in from the right.
 * - The player and song picker slide up from the bottom.
 * - "Reduce motion" turns all of these into quick fades.
 */

private typealias NavScope = AnimatedContentTransitionScope<NavBackStackEntry>

private const val DURATION = 300
private fun <T> motion() = tween<T>(DURATION, easing = FastOutSlowInEasing)

private val NavScope.from get() = initialState.destination.route
private val NavScope.to get() = targetState.destination.route

/** +1 when moving to a tab on the right, -1 to the left, null if either side isn't a tab. */
private fun NavScope.tabDirection(): Int? {
    val a = Tab.of(from)?.ordinal ?: return null
    val b = Tab.of(to)?.ordinal ?: return null
    return if (b >= a) 1 else -1
}

fun NavScope.enter(): EnterTransition {
    if (Settings.reduceMotion) return fadeIn(tween(150))
    if (Routes.isOverlay(to)) return slideInVertically(motion()) { it }
    val dir = tabDirection()
    return if (dir != null) {
        slideInHorizontally(motion()) { dir * it / 5 } + fadeIn(tween(220, delayMillis = 60))
    } else {
        slideInHorizontally(motion()) { it } + fadeIn(motion())
    }
}

fun NavScope.exit(): ExitTransition {
    if (Settings.reduceMotion) return fadeOut(tween(150))
    if (Routes.isOverlay(to)) return fadeOut(tween(DURATION, delayMillis = 150))
    val dir = tabDirection()
    return if (dir != null) {
        slideOutHorizontally(motion()) { -dir * it / 5 } + fadeOut(tween(160))
    } else {
        slideOutHorizontally(motion()) { -it / 4 } + fadeOut(motion())
    }
}

fun NavScope.popEnter(): EnterTransition {
    if (Settings.reduceMotion || Routes.isOverlay(from)) return fadeIn(tween(150))
    return slideInHorizontally(motion()) { -it / 4 } + fadeIn(motion())
}

fun NavScope.popExit(): ExitTransition {
    if (Settings.reduceMotion) return fadeOut(tween(150))
    if (Routes.isOverlay(from)) return slideOutVertically(motion()) { it }
    return slideOutHorizontally(motion()) { it } + fadeOut(motion())
}
