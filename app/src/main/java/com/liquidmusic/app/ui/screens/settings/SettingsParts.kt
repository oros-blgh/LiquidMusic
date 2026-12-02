package com.liquidmusic.app.ui.screens.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.ui.components.rememberHaptics
import com.liquidmusic.app.ui.theme.LiquidColors

/*
 * Building blocks shared by the Settings and Advanced settings screens.
 * Each section is one rounded group of rows; every option is visible on the
 * row itself (no hidden dropdowns).
 */

/** Page frame: back button, big title, scrolling list of sections. */
@Composable
fun SettingsPage(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().background(LiquidColors.Base),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item {
            Row(Modifier.statusBarsPadding().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.offset(x = (-8).dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = LiquidColors.OnPrimaryText)
                }
                Text(title, style = MaterialTheme.typography.headlineMedium, color = LiquidColors.OnPrimaryText)
            }
        }
        content()
    }
}

/** A titled group of rows on one rounded surface, separated by hairlines. */
@Composable
fun SettingsSection(title: String, footer: String? = null, rows: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = LiquidColors.OnPrimaryText,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
        )
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(LiquidColors.Elevated),
            content = rows
        )
        if (footer != null) {
            Text(
                footer,
                style = MaterialTheme.typography.bodySmall,
                color = LiquidColors.Muted,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp)
            )
        }
    }
}

/** Hairline between rows inside a section. */
@Composable
fun RowDivider() = HorizontalDivider(Modifier.padding(start = 16.dp), color = LiquidColors.SoftBorder)

/** Title + optional one-line explanation, used by every row. */
@Composable
internal fun RowLabel(title: String, subtitle: String?, modifier: Modifier = Modifier, titleColor: Color = LiquidColors.OnPrimaryText) {
    Column(modifier) {
        Text(title, color = titleColor, style = MaterialTheme.typography.bodyLarge)
        if (subtitle != null) {
            Text(subtitle, color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** On/off setting. The whole row is tappable. */
@Composable
fun SwitchSetting(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    val haptics = rememberHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { haptics.tick(); onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowLabel(title, subtitle, Modifier.weight(1f).padding(end = 12.dp))
        Switch(
            checked = checked,
            onCheckedChange = { haptics.tick(); onChange(it) },
            colors = SwitchDefaults.colors(
                checkedThumbColor = LiquidColors.Base,
                checkedTrackColor = Settings.accent,
                checkedBorderColor = Settings.accent,
                uncheckedThumbColor = LiquidColors.Muted,
                uncheckedTrackColor = LiquidColors.Recessed,
                uncheckedBorderColor = LiquidColors.SoftBorder
            )
        )
    }
}

/** Pick one of a few options, all shown as a segmented control under the title. */
@Composable
fun <T> ChoiceSetting(
    title: String,
    subtitle: String? = null,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        RowLabel(title, subtitle)
        Spacer(Modifier.height(12.dp))
        Segmented(options, selected, label, onSelect)
    }
}

/** A row of equal-width options inside a recessed track; the selected one fills with the accent. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val haptics = rememberHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(LiquidColors.Recessed)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val bg by animateColorAsState(if (isSelected) Settings.accent else Color.Transparent, tween(200), label = "segBg")
            val fg by animateColorAsState(if (isSelected) LiquidColors.Base else LiquidColors.OnPrimaryText, tween(200), label = "segFg")
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg)
                    .clickable {
                        if (!isSelected) haptics.tick()
                        onSelect(option)
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label(option),
                    color = fg,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
        }
    }
}

/** Opens another page or system screen. Optional [value] shows the current choice. */
@Composable
fun LinkSetting(title: String, subtitle: String? = null, value: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowLabel(title, subtitle, Modifier.weight(1f).padding(end = 12.dp))
        if (value != null) Text(value, color = Settings.accent, fontWeight = FontWeight.SemiBold)
        Icon(Icons.Default.ChevronRight, null, tint = LiquidColors.Muted, modifier = Modifier.size(22.dp))
    }
}

/** A labelled slider. [onDone] fires when the finger lifts. */
@Composable
fun SliderSetting(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    subtitle: String? = null
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowLabel(title, subtitle, Modifier.weight(1f).padding(end = 12.dp))
            Text(valueText, color = Settings.accent, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onDone,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = Settings.accent,
                activeTrackColor = Settings.accent,
                inactiveTrackColor = LiquidColors.Recessed,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent
            )
        )
    }
}

/** A name and a figure, e.g. a line of the storage breakdown. */
@Composable
fun ValueRow(title: String, value: String, subtitle: String? = null, bold: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowLabel(title, subtitle, Modifier.weight(1f).padding(end = 12.dp))
        Text(value, color = LiquidColors.OnPrimaryText, fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Medium)
    }
}

/** A one-off action, e.g. "Clear history". [destructive] actions are shown in red. */
@Composable
fun ActionSetting(title: String, subtitle: String? = null, destructive: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowLabel(
            title,
            subtitle,
            Modifier.weight(1f),
            titleColor = if (destructive) LiquidColors.Danger else LiquidColors.OnPrimaryText
        )
    }
}
