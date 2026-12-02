package com.liquidmusic.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.ui.theme.LiquidColors
import com.liquidmusic.app.ui.theme.SectionTitleStyle

/* Screen and section titles. */

/** Big section title with an optional "more" chevron. */
@Composable
fun HomeSection(title: String, modifier: Modifier = Modifier, caption: String? = null, onMore: (() -> Unit)? = null) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onMore != null) Modifier.clickable(onClick = onMore) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            caption?.let { Text(it.uppercase(), color = LiquidColors.Muted, style = MaterialTheme.typography.labelMedium) }
            Text(title, style = SectionTitleStyle, color = LiquidColors.OnPrimaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onMore != null) Icon(Icons.Default.ChevronRight, "More", tint = LiquidColors.OnPrimaryText, modifier = Modifier.size(28.dp))
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.headlineMedium, color = LiquidColors.OnPrimaryText, modifier = modifier)
}
