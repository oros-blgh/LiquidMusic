package com.liquidmusic.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.liquidmusic.app.ui.theme.LiquidColors

/**
 * Covers for the automatic playlists: one flat brand colour and one glyph.
 * The three share the same construction so they read as a family.
 */
@Composable
fun LikedArt(modifier: Modifier = Modifier) =
    FlatArt(LiquidColors.Amber, Icons.Rounded.Favorite, modifier)

@Composable
fun DownloadedArt(modifier: Modifier = Modifier) =
    FlatArt(LiquidColors.Mercury, Icons.Rounded.Download, modifier)

@Composable
fun HistoryArt(modifier: Modifier = Modifier) =
    FlatArt(LiquidColors.OnPrimaryText, Icons.Rounded.History, modifier)

@Composable
private fun FlatArt(color: Color, icon: ImageVector, modifier: Modifier) {
    BoxWithConstraints(modifier.background(color), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = LiquidColors.Base, modifier = Modifier.size(minOf(maxWidth, maxHeight) * 0.42f))
    }
}
