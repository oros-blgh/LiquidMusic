package com.liquidmusic.app.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.liquidmusic.app.data.Covers
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Loads artwork bitmaps for the Media3 session, so the lockscreen, notification
 * and Bluetooth displays all show the real album art rather than a placeholder.
 *
 * Media3 1.5 ships a built-in `DataSourceBitmapLoader` for this, but 1.4 doesn't,
 * so we provide one that reuses the app's OkHttp client for http(s) URLs and the
 * ContentResolver for file://, content:// and friends.
 */
class LiquidBitmapLoader(private val context: Context) : BitmapLoader {

    // Single-thread executor — the system only asks us for one artwork at a time.
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "liquid-art-loader").apply { isDaemon = true }
    }

    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        Futures.submit(Callable {
            BitmapFactory.decodeByteArray(data, 0, data.size)
                ?: throw IllegalArgumentException("Couldn't decode artwork bytes")
        }, executor)

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        Futures.submit(Callable {
            when (uri.scheme?.lowercase()) {
                "http", "https" -> Covers.fetchSquare(uri.toString(), NOTIFICATION_ART_PX)
                    ?: throw IOException("Couldn't load artwork from $uri")
                else -> {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IOException("Couldn't open $uri")
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: throw IOException("Couldn't decode artwork at $uri")
                }
            }
        }, executor)

    private companion object {
        const val NOTIFICATION_ART_PX = 720
    }
}
