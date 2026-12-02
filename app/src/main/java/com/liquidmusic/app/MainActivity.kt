package com.liquidmusic.app

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Extractor
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.data.UiScale
import com.liquidmusic.app.ui.navigation.LiquidRoot
import com.liquidmusic.app.ui.theme.LiquidMusicTheme
import kotlin.math.roundToInt

/**
 * The only activity. It connects to the playback service while visible and
 * forwards "open the player" / shared-link intents to the UI.
 */
class MainActivity : ComponentActivity() {
    companion object {
        /** Intent extra: open straight into the full player (notification, widget). */
        const val EXTRA_OPEN_PLAYER = "open_player"
    }

    private var openPlayerRequest by mutableStateOf(false)
    private var openSearchRequest by mutableStateOf(false)

    /**
     * "Interface size" and "Text size" are applied to the activity's whole
     * configuration, so sheets, dialogs and menus scale along with the screens.
     */
    override fun attachBaseContext(newBase: Context) {
        Settings.load(newBase)
        super.attachBaseContext(scaled(newBase))
    }

    private fun scaled(base: Context): Context {
        val system = base.resources.configuration
        val scale = if (Settings.uiAuto) UiScale.auto(system.smallestScreenWidthDp) else Settings.uiScale
        if (scale == 1f && Settings.textScale == 1f) return base
        // Only what changes is filled in; everything else follows the phone.
        val override = Configuration().apply {
            densityDpi = (system.densityDpi * scale).roundToInt()
            screenWidthDp = (system.screenWidthDp / scale).roundToInt()
            screenHeightDp = (system.screenHeightDp / scale).roundToInt()
            smallestScreenWidthDp = (system.smallestScreenWidthDp / scale).roundToInt()
            fontScale = system.fontScale * Settings.textScale
        }
        return base.createConfigurationContext(override)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Settings.load(this)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            LiquidMusicTheme {
                LiquidRoot(
                    openPlayer = openPlayerRequest,
                    openSearch = openSearchRequest,
                    onRequestsHandled = {
                        openPlayerRequest = false
                        openSearchRequest = false
                    }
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

    /** Opens the player (notification / widget tap) or searches a YouTube link shared to the app. */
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
