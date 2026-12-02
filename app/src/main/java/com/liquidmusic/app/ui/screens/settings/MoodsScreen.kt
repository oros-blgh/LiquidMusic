package com.liquidmusic.app.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Mood
import com.liquidmusic.app.data.Moods
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.ui.components.ConfirmDialog
import com.liquidmusic.app.ui.components.liquidFieldColors
import com.liquidmusic.app.ui.theme.LiquidColors

/** Edit the mood chips shown on Home. */
@Composable
fun MoodsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Int?>(null) } // index, or -1 for a new mood
    var confirmReset by remember { mutableStateOf(false) }
    val moods = Moods.list

    fun save(list: List<Mood>) = Moods.save(context, list)
    fun move(from: Int, to: Int) = save(moods.toMutableList().apply { add(to, removeAt(from)) })

    SettingsPage("Moods", onBack) {
        item {
            SettingsSection("On Home") {
                SwitchSetting("Show mood chips", null, Settings.showMoods) { Settings.setShowMoods(context, it) }
            }
        }
        item {
            SettingsSection("Your moods", footer = "Tap a mood to change its name or the music it looks for.") {
                moods.forEachIndexed { i, mood ->
                    if (i > 0) RowDivider()
                    Row(
                        Modifier.fillMaxWidth().clickable { editing = i }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                mood.name,
                                color = if (mood.visible) LiquidColors.OnPrimaryText else LiquidColors.Muted,
                                style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (mood.visible) mood.search else "Hidden",
                                color = LiquidColors.Muted, style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        SmallButton(Icons.Default.KeyboardArrowUp, "Move ${mood.name} up", enabled = i > 0) { move(i, i - 1) }
                        SmallButton(Icons.Default.KeyboardArrowDown, "Move ${mood.name} down", enabled = i < moods.lastIndex) { move(i, i + 1) }
                        SmallButton(
                            if (mood.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            if (mood.visible) "Hide ${mood.name}" else "Show ${mood.name}"
                        ) { save(moods.toMutableList().apply { set(i, mood.copy(visible = !mood.visible)) }) }
                    }
                }
                if (moods.isNotEmpty()) RowDivider()
                ActionSetting("Add a mood", "Name it anything: Gym, Night drive, Sunday…") { editing = -1 }
                RowDivider()
                ActionSetting("Restore the original moods", destructive = true) { confirmReset = true }
            }
        }
    }

    editing?.let { index ->
        val existing = moods.getOrNull(index)
        MoodDialog(
            existing = existing,
            taken = moods.filterIndexed { i, _ -> i != index }.map { it.name.lowercase() }.toSet(),
            onDismiss = { editing = null },
            onDelete = {
                save(moods.filterIndexed { i, _ -> i != index })
                editing = null
            },
            onSave = { name, search ->
                val mood = Mood(name, search.ifBlank { "$name songs" }, existing?.visible ?: true)
                save(if (existing == null) moods + mood else moods.toMutableList().apply { set(index, mood) })
                editing = null
                AppState.toast("Saved $name")
            }
        )
    }

    if (confirmReset) {
        ConfirmDialog(
            title = "Restore the original moods?",
            text = "Your own moods and changes will be removed.",
            confirmLabel = "Restore",
            onConfirm = { Moods.reset(context) },
            onDismiss = { confirmReset = false }
        )
    }
}

@Composable
private fun SmallButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(40.dp)) {
        Icon(icon, label, tint = if (enabled) LiquidColors.OnPrimaryText else LiquidColors.SoftBorder)
    }
}

@Composable
private fun MoodDialog(
    existing: Mood?,
    taken: Set<String>,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (name: String, search: String) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var search by remember { mutableStateOf(existing?.search ?: "") }
    val duplicate = name.trim().lowercase() in taken
    val valid = name.isNotBlank() && !duplicate

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LiquidColors.Elevated,
        title = { Text(if (existing == null) "New mood" else "Edit mood") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(24) },
                    label = { Text("Name") }, singleLine = true,
                    isError = duplicate,
                    supportingText = if (duplicate) ({ Text("You already have a mood with this name") }) else null,
                    shape = RoundedCornerShape(14.dp), colors = liquidFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = search, onValueChange = { search = it.take(80) },
                    label = { Text("Music to look for") },
                    placeholder = { Text("e.g. night drive synthwave") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp), colors = liquidFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                if (existing != null) {
                    TextButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, null, tint = LiquidColors.Danger)
                        Text("  Delete this mood", color = LiquidColors.Danger)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), search.trim()) }, enabled = valid) {
                Text("Save", color = if (valid) Settings.accent else LiquidColors.Muted)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = LiquidColors.OnPrimaryText) } }
    )
}
