package com.liquidmusic.app.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.ui.components.rememberHaptics
import com.liquidmusic.app.ui.theme.LiquidColors

/**
 * The bottom dock.
 *
 * Three fixed-width slots sit on top of an accent "pill" that is painted, not
 * laid out: switching tabs only redraws, so it stays smooth. The pill's two
 * edges spring at different speeds — the leading edge runs ahead and the
 * trailing edge catches up — so it stretches like a drop of liquid and settles.
 */
@Composable
fun LiquidDock(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    val accent = Settings.accent
    val index = selected.ordinal

    // Which way the pill is travelling decides which edge leads.
    var lastIndex by remember { mutableIntStateOf(index) }
    val movingRight = index >= lastIndex
    LaunchedEffect(index) { lastIndex = index }

    val lead = if (Settings.reduceMotion) snap() else spring<Float>(dampingRatio = 0.8f, stiffness = 900f)
    val trail = if (Settings.reduceMotion) snap() else spring<Float>(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow)
    val left by animateFloatAsState(index.toFloat(), if (movingRight) trail else lead, label = "dockLeft")
    val right by animateFloatAsState(index + 1f, if (movingRight) lead else trail, label = "dockRight")

    val shape = RoundedCornerShape(32.dp)
    Row(
        modifier
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
            .fillMaxWidth()
            .height(62.dp)
            .clip(shape)
            .background(LiquidColors.Elevated)
            .border(1.dp, LiquidColors.SoftBorder, shape)
            .padding(6.dp)
            .drawBehind {
                val slot = size.width / Tab.entries.size
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(left * slot, 0f),
                    size = Size((right - left) * slot, size.height),
                    cornerRadius = CornerRadius(size.height / 2f)
                )
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Tab.entries.forEach { tab ->
            val isSelected = tab == selected
            val tint by animateColorAsState(
                if (isSelected) LiquidColors.Base else LiquidColors.Muted,
                tween(180),
                label = "dockTint"
            )
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(26.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null // the pill itself is the feedback
                    ) {
                        if (!isSelected) haptics.tick()
                        onSelect(tab)
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (isSelected) tab.selectedIcon else tab.icon,
                    contentDescription = tab.label,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
                AnimatedVisibility(
                    visible = isSelected,
                    enter = fadeIn(tween(200, delayMillis = 60)) + expandHorizontally(tween(220)),
                    exit = fadeOut(tween(90)) + shrinkHorizontally(tween(180))
                ) {
                    Text(
                        tab.label,
                        color = tint,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}
