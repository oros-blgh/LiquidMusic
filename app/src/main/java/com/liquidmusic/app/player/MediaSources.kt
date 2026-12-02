package com.liquidmusic.app.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.Http
import java.io.File

/** Process-wide stream cache. SimpleCache must only ever have one instance per folder. */
object MediaCache {
    const val MAX_BYTES = 512L * 1024 * 1024
    @Volatile private var cache: SimpleCache? = null

    fun get(context: Context): SimpleCache =
        cache ?: synchronized(this) {
            cache ?: SimpleCache(
                dir(context),
                LeastRecentlyUsedCacheEvictor(MAX_BYTES),
                StandaloneDatabaseProvider(context.applicationContext)
            ).also { cache = it }
        }

    fun dir(context: Context) = File(context.cacheDir, "media")
}

/**
 * Streamed YouTube songs: resolved lazily + cached on disk, so replays and
 * seeking back don't hit the network. Local files skip the cache.
 */
class RoutingMediaSourceFactory(context: Context) : MediaSource.Factory {
    private val local = DefaultMediaSourceFactory(context)
    private val remote: ProgressiveMediaSource.Factory

    init {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(Http.MOBILE_UA)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val resolving = ResolvingDataSource.Factory(DefaultDataSource.Factory(context, http)) { spec ->
            if (StreamResolver.isResolvable(spec.uri)) {
                spec.withUri(Uri.parse(StreamResolver.resolve(spec.uri.toString())))
            } else spec
        }
        val cached = CacheDataSource.Factory()
            .setCache(MediaCache.get(context))
            .setUpstreamDataSourceFactory(resolving)
            // Key on the page URL + quality, not the (expiring) stream URL.
            .setCacheKeyFactory { spec -> "${spec.uri}|${AppState.mediaQuality}" }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        remote = ProgressiveMediaSource.Factory(cached)
    }

    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory {
        local.setDrmSessionManagerProvider(provider)
        remote.setDrmSessionManagerProvider(provider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory {
        local.setLoadErrorHandlingPolicy(policy)
        remote.setLoadErrorHandlingPolicy(policy)
        return this
    }

    override fun getSupportedTypes(): IntArray = local.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        if (StreamResolver.isResolvable(mediaItem.localConfiguration?.uri)) remote.createMediaSource(mediaItem)
        else local.createMediaSource(mediaItem)
}
