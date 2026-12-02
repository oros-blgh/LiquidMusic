package com.liquidmusic.app.ui.screens.settings

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Covers
import com.liquidmusic.app.data.Downloads
import com.liquidmusic.app.data.MusicDb
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.data.Storage
import com.liquidmusic.app.data.UiScale
import com.liquidmusic.app.player.MediaCache
import com.liquidmusic.app.player.StreamResolver
import com.liquidmusic.app.ui.components.ConfirmDialog
import com.liquidmusic.app.ui.components.liquidFieldColors
import com.liquidmusic.app.ui.theme.LiquidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/* Interface size, the storage breakdown and the danger zone. */

internal fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private fun percent(v: Float) = "${(v * 100).roundToInt()}%"

/** Interface and text size. Changes redraw the whole app, so they apply when the finger lifts. */
@Composable
internal fun SizeSection() {
    val context = LocalContext.current
    // The screen width this activity sees is already scaled; undo that to find the phone's own.
    val applied = if (Settings.uiAuto) null else Settings.uiScale
    val seen = LocalConfiguration.current.smallestScreenWidthDp
    val systemWidth = remember(seen) {
        context.applicationContext.resources.configuration.smallestScreenWidthDp.takeIf { it > 0 } ?: seen
    }
    val autoScale = UiScale.auto(systemWidth)
    val effective = applied ?: autoScale
    var size by remember(effective) { mutableFloatStateOf(effective) }
    var text by remember(Settings.textScale) { mutableFloatStateOf(Settings.textScale) }
    fun redraw() { context.findActivity()?.recreate() }

    SettingsSection("Size", footer = "The screen refreshes when you let go of a slider.") {
        SwitchSetting(
            "Fit to this phone",
            "Picks a size from your screen's width, currently ${percent(autoScale)}",
            Settings.uiAuto
        ) { on ->
            Settings.setUiScale(context, on, if (on) Settings.uiScale else autoScale)
            redraw()
        }
        RowDivider()
        SliderSetting(
            title = "Interface size",
            subtitle = "Buttons, artwork, spacing and text",
            valueText = percent(size),
            value = size,
            range = UiScale.MIN..UiScale.MAX,
            steps = ((UiScale.MAX - UiScale.MIN) / 0.05f).roundToInt() - 1,
            onChange = { size = (it * 20).roundToInt() / 20f },
            onDone = {
                if (size != effective) {
                    Settings.setUiScale(context, auto = false, scale = size)
                    redraw()
                }
            }
        )
        RowDivider()
        SliderSetting(
            title = "Text size",
            subtitle = "Words only, on top of your phone's font size",
            valueText = percent(text),
            value = text,
            range = UiScale.TEXT_MIN..UiScale.TEXT_MAX,
            steps = ((UiScale.TEXT_MAX - UiScale.TEXT_MIN) / 0.05f).roundToInt() - 1,
            onChange = { text = (it * 20).roundToInt() / 20f },
            onDone = {
                if (text != Settings.textScale) {
                    Settings.setTextScale(context, text)
                    redraw()
                }
            }
        )
    }
}

private data class Usage(
    val songs: Long,
    val savedCovers: Long,
    val streamCache: Long,
    val coverCache: Long,
    val libraryData: Long,
    val otherCache: Long
) {
    val total get() = songs + savedCovers + streamCache + coverCache + libraryData + otherCache
}

private fun measure(context: Context): Usage {
    val root = Storage.root(context)
    val covers = Storage.sizeBytes(Storage.covers(context))
    val stream = Storage.sizeBytes(MediaCache.dir(context))
    val images = Storage.sizeBytes(Storage.imageCache(context))
    val caches = Storage.sizeBytes(context.cacheDir) + (context.externalCacheDir?.let { Storage.sizeBytes(it) } ?: 0L)
    val data = File(context.applicationInfo.dataDir)
    val library = listOf("databases", "shared_prefs", "files", "no_backup").sumOf { Storage.sizeBytes(File(data, it)) }
    // If there's no external storage, the music folder lives inside "files": don't count it twice.
    val inside = if (root.absolutePath.startsWith(context.filesDir.absolutePath)) Storage.sizeBytes(root) else 0L
    return Usage(
        songs = (Storage.sizeBytes(root) - covers).coerceAtLeast(0L),
        savedCovers = covers,
        streamCache = stream,
        coverCache = images,
        libraryData = (library - inside).coerceAtLeast(0L),
        otherCache = (caches - stream - images).coerceAtLeast(0L)
    )
}

/** Empties the stream cache through the cache itself; its folder can't be deleted while it's open. */
private fun clearStreamCache(context: Context) {
    val cache = MediaCache.get(context)
    cache.keys.toList().forEach { cache.removeResource(it) }
    StreamResolver.clear()
}

@OptIn(ExperimentalCoilApi::class)
private fun clearCoverCache(context: Context) {
    context.imageLoader.memoryCache?.clear()
    context.imageLoader.diskCache?.clear()
    Covers.missing.clear()
}

/** What Liquid takes up on the phone, with the parts that can safely be thrown away. */
@Composable
internal fun StorageSection(version: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    var sharpening by remember { mutableStateOf(false) }
    val usage by produceState<Usage?>(null, version, AppState.libraryVersion) {
        value = withContext(Dispatchers.IO) { measure(app) }
    }
    fun size(pick: (Usage) -> Long) = usage?.let { formatSize(pick(it)) } ?: "…"

    SettingsSection("Storage", footer = "Not counting the app itself. Music found by \"Scan phone\" belongs to your phone, not to Liquid.") {
        ValueRow("Used by Liquid", size { it.total }, bold = true)
        RowDivider()
        ValueRow("Downloaded and imported songs", size { it.songs })
        ValueRow("Their covers and playlist pictures", size { it.savedCovers })
        ValueRow("Stream cache", size { it.streamCache }, "Recently streamed songs. Limit: ${Settings.cacheMb} MB")
        ValueRow("Cover cache", size { it.coverCache })
        ValueRow("Library, settings and history", size { it.libraryData })
        ValueRow("Temporary files", size { it.otherCache })
        RowDivider()
        ActionSetting("Clear stream cache", "Frees space. Downloads stay.") {
            scope.launch {
                withContext(Dispatchers.IO) { clearStreamCache(app) }
                onChanged()
                AppState.toast("Stream cache cleared")
            }
        }
        RowDivider()
        ActionSetting("Clear cover cache", "Covers load again as you browse") {
            scope.launch {
                withContext(Dispatchers.IO) { clearCoverCache(app) }
                onChanged()
                AppState.toast("Cover cache cleared")
            }
        }
        RowDivider()
        ActionSetting(
            "Sharpen downloaded covers",
            if (sharpening) "Working…" else "Replaces blurry covers saved by earlier versions. Needs internet."
        ) {
            if (sharpening) return@ActionSetting
            sharpening = true
            scope.launch {
                val n = withContext(Dispatchers.IO) {
                    try {
                        Covers.sharpenDownloads(MusicDb.get(app))
                    } catch (e: Exception) {
                        -1
                    }.also { if (it > 0) clearCoverCache(app) }
                }
                sharpening = false
                onChanged()
                AppState.onLibraryChanged(app)
                AppState.toast(
                    when {
                        n < 0 -> "Couldn't update the covers"
                        n == 0 -> "No covers could be made sharper"
                        n == 1 -> "1 cover sharpened"
                        else -> "$n covers sharpened"
                    }
                )
            }
        }
    }
}

private enum class Danger { DOWNLOADS, RESET, ERASE }

/** The irreversible actions, each behind a confirmation. */
@Composable
internal fun DangerZone(onChanged: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf<Danger?>(null) }

    SettingsSection("Danger zone") {
        ActionSetting(
            "Delete all downloads",
            "Removes every downloaded and imported file, and stops downloads in progress",
            destructive = true
        ) { asking = Danger.DOWNLOADS }
        RowDivider()
        ActionSetting(
            "Reset all settings",
            "Looks, moods and options go back to how they started. Your music stays.",
            destructive = true
        ) { asking = Danger.RESET }
        RowDivider()
        ActionSetting(
            "Erase all app data",
            "A completely fresh Liquid: downloads, library, playlists, history and settings",
            destructive = true
        ) { asking = Danger.ERASE }
    }

    when (asking) {
        Danger.DOWNLOADS -> ConfirmDialog(
            title = "Delete all downloads?",
            text = "Every downloaded and imported file will be deleted. Downloaded songs stay liked and in your " +
                "playlists, and stream again. Imported files are gone for good. Music found by \"Scan phone\" is not touched.",
            confirmLabel = "Delete",
            onConfirm = {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        try {
                            Downloads.cancelAll(app)
                            delay(600) // let a running download notice it was cancelled
                            MusicDb.get(app).deleteAppFiles(app)
                            true
                        } catch (e: Exception) {
                            false
                        }
                    }
                    Downloads.clearFinished(app)
                    AppState.repairQueue()
                    AppState.onLibraryChanged(app)
                    onChanged()
                    AppState.toast(if (ok) "Downloads deleted" else "Couldn't delete everything. Try again.")
                }
            },
            onDismiss = { asking = null }
        )

        Danger.RESET -> ConfirmDialog(
            title = "Reset all settings?",
            text = "Colours, sizes, moods and every other option return to their defaults. " +
                "Downloads, playlists, likes and history are kept.",
            confirmLabel = "Reset",
            onConfirm = {
                Settings.reset(app)
                AppState.toast("Settings reset")
                context.findActivity()?.recreate()
            },
            onDismiss = { asking = null }
        )

        Danger.ERASE -> EraseDialog(
            onDismiss = { asking = null },
            onErase = {
                asking = null
                AppState.clearQueue()
                scope.launch {
                    withContext(Dispatchers.IO) {
                        try {
                            Downloads.cancelAll(app)
                        } catch (_: Exception) {
                        }
                        (app.getExternalFilesDirs(null) + app.externalCacheDirs)
                            .filterNotNull()
                            .forEach { dir -> dir.listFiles()?.forEach { it.deleteRecursively() } }
                    }
                    // Android wipes everything Liquid owns and closes the app.
                    val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                    if (!manager.clearApplicationUserData()) {
                        AppState.toast("Couldn't erase. Use your phone's app settings → Storage → Clear data.")
                    }
                }
            }
        )

        null -> Unit
    }
}

/** Erasing everything asks for a typed word, so it can't happen by two stray taps. */
@Composable
private fun EraseDialog(onDismiss: () -> Unit, onErase: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    val ready = typed.trim().equals("erase", ignoreCase = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LiquidColors.Elevated,
        title = { Text("Erase everything?") },
        text = {
            androidx.compose.foundation.layout.Column {
                Text(
                    "All downloads, imported files, playlists, likes, history and settings will be permanently deleted. " +
                        "Liquid will close. This can't be undone.\n\nType erase to confirm."
                )
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = liquidFieldColors(),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onErase, enabled = ready) {
                Text("Erase everything", color = if (ready) LiquidColors.Danger else LiquidColors.Muted)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = LiquidColors.OnPrimaryText) } }
    )
}
