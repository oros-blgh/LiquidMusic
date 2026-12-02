package com.liquidmusic.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.view.KeyEvent
import android.widget.RemoteViews
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.session.MediaButtonReceiver
import coil.imageLoader
import coil.request.ImageRequest
import com.liquidmusic.app.MainActivity
import com.liquidmusic.app.R
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.data.Track
import com.liquidmusic.app.data.coverModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class LiquidWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // The service may not be running: show the last known song.
        val p = Settings.prefs(context)
        val views = WidgetUpdater.build(
            context,
            p.getString(WidgetUpdater.KEY_TITLE, null),
            p.getString(WidgetUpdater.KEY_ARTIST, null),
            playing = false,
            cover = null
        )
        appWidgetManager.updateAppWidget(appWidgetIds, views)
    }
}

/** Pushes the current song to every home-screen widget. Buttons go through Media3's media-button path. */
object WidgetUpdater {
    const val KEY_TITLE = "widget_title"
    const val KEY_ARTIST = "widget_artist"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var coverJob: Job? = null
    private var coverKey: String? = null
    private var coverBitmap: Bitmap? = null

    fun update(context: Context, track: Track?, playing: Boolean, progress: Float = -1f) {
        val ctx = context.applicationContext
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = mgr.getAppWidgetIds(ComponentName(ctx, LiquidWidgetProvider::class.java))
        if (ids.isEmpty()) return

        Settings.prefs(ctx).edit()
            .putString(KEY_TITLE, track?.title)
            .putString(KEY_ARTIST, track?.artist)
            .apply()

        val model = coverModel(track?.thumbnail)
        val sameCover = model != null && model == coverKey
        mgr.updateAppWidget(ids, build(ctx, track?.title, track?.artist, playing, if (sameCover) coverBitmap else null, progress))
        if (sameCover || model == null) {
            if (model == null) { coverKey = null; coverBitmap = null }
            return
        }

        coverJob?.cancel()
        coverJob = scope.launch {
            val request = ImageRequest.Builder(ctx).data(model).size(256).allowHardware(false).build()
            val loaded = ctx.imageLoader.execute(request).drawable?.toBitmap() ?: return@launch
            // Crop to a square; squeezing a wide thumbnail into one distorts it.
            val bmp = ThumbnailUtils.extractThumbnail(loaded, 256, 256)
            coverKey = model
            coverBitmap = bmp
            mgr.updateAppWidget(ids, build(ctx, track?.title, track?.artist, playing, bmp, progress))
        }
    }

    fun build(context: Context, title: String?, artist: String?, playing: Boolean, cover: Bitmap?, progress: Float = -1f): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.liquid_widget)
        views.setTextViewText(R.id.widget_title, title ?: "Liquid Music")
        views.setTextViewText(R.id.widget_artist, artist ?: "Not playing")
        if (cover != null) views.setImageViewBitmap(R.id.widget_cover, cover)
        else views.setImageViewResource(R.id.widget_cover, R.drawable.widget_cover_placeholder)
        views.setImageViewResource(
            R.id.widget_play,
            if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )
        // Progress fill: scale the 2dp bar to a fraction of the widget's width.
        // Setting a fractional width via setViewLayoutWidth requires API 31; before
        // that, we approximate using a fixed dp (reasonable for 4x1 widgets).
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val pct = progress.coerceIn(0f, 1f)
            views.setFloat(R.id.widget_progress_fill, "setAlpha", if (progress >= 0f) 1f else 0f)
            if (progress >= 0f) {
                views.setViewLayoutWidth(R.id.widget_progress_fill, pct, android.util.TypedValue.COMPLEX_UNIT_FRACTION_PARENT)
            }
        }
        views.setOnClickPendingIntent(R.id.widget_prev, mediaButton(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        views.setOnClickPendingIntent(R.id.widget_play, mediaButton(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        views.setOnClickPendingIntent(R.id.widget_next, mediaButton(context, KeyEvent.KEYCODE_MEDIA_NEXT))
        views.setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(
                context, 10,
                Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PLAYER, true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        )
        return views
    }

    private fun mediaButton(context: Context, keyCode: Int): PendingIntent {
        val intent = Intent(Intent.ACTION_MEDIA_BUTTON)
            .setComponent(ComponentName(context, MediaButtonReceiver::class.java))
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        return PendingIntent.getBroadcast(
            context, keyCode, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
