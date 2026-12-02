package com.liquidmusic.app

import android.app.Application
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Extractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class LiquidApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppState.loadPrefs(this)
        AppState.onLibraryChanged(this)
        // Warm up NewPipe off the main thread so the first search is faster.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { Extractor.init() } }
    }
}
