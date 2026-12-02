package com.liquidmusic.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import com.liquidmusic.app.data.Storage
import com.liquidmusic.app.ui.components.SharpCoverInterceptor
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Extractor
import com.liquidmusic.app.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class LiquidApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(SharpCoverInterceptor()) }
            .diskCache {
                DiskCache.Builder()
                    .directory(Storage.imageCache(this))
                    .maxSizeBytes(250L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .build()

    override fun onCreate() {
        super.onCreate()
        Settings.load(this)
        AppState.onLibraryChanged(this)
        // Warm up NewPipe off the main thread so the first search is faster.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { Extractor.init() } }
    }
}
