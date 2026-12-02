package com.liquidmusic.app.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/** One row in the downloads list. */
data class DownloadItem(
    val id: UUID,
    val url: String,
    val title: String,
    val state: WorkInfo.State,
    val progress: Int, // 0..100, -1 = unknown
    val error: String?
) {
    val isActive get() = state == WorkInfo.State.RUNNING || state == WorkInfo.State.ENQUEUED || state == WorkInfo.State.BLOCKED
}

/** Background downloads via WorkManager: survive closing the app, retry, respect Wi-Fi-only. */
object Downloads {
    const val TAG = "liquid_download"
    private const val URL_TAG = "u:"
    private const val TITLE_TAG = "t:"

    fun enqueue(context: Context, track: Track) {
        if (track.isLocal || track.url.isBlank()) return
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (Settings.wifiOnlyDownloads) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresStorageNotLow(true)
            .build()
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setInputData(
                workDataOf(
                    "url" to track.url,
                    "title" to track.title,
                    "artist" to track.artist,
                    "thumbnail" to track.thumbnail,
                    "duration" to track.duration
                )
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(URL_TAG + track.url)
            .addTag(TITLE_TAG + track.title.take(120))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("dl:" + track.url, ExistingWorkPolicy.KEEP, request)
    }

    /** Queues every song that isn't downloaded yet. Returns how many were queued. */
    fun enqueueAll(context: Context, tracks: List<Track>): Int {
        val todo = tracks.filter { !it.isLocal && AppState.downloadedPath(it.url) == null }.distinctBy { it.url }
        todo.forEach { enqueue(context, it) }
        return todo.size
    }

    fun cancel(context: Context, id: UUID) {
        WorkManager.getInstance(context).cancelWorkById(id)
    }

    /** Stops every queued and running download. */
    fun cancelAll(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG).result.get()
    }

    fun clearFinished(context: Context) {
        WorkManager.getInstance(context).pruneWork()
    }

    fun observe(context: Context): Flow<List<DownloadItem>> =
        WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG).map { infos ->
            infos.map { info ->
                DownloadItem(
                    id = info.id,
                    url = info.tags.firstOrNull { it.startsWith(URL_TAG) }?.removePrefix(URL_TAG) ?: "",
                    title = info.tags.firstOrNull { it.startsWith(TITLE_TAG) }?.removePrefix(TITLE_TAG) ?: "Song",
                    state = info.state,
                    progress = info.progress.getInt("pct", -1),
                    error = info.outputData.getString("error")
                )
            }.sortedWith(compareBy({ !it.isActive }, { it.title }))
        }
}

class DownloadWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val url = inputData.getString("url") ?: return Result.failure()
        val title = inputData.getString("title") ?: "Unknown"
        val artist = inputData.getString("artist") ?: ""
        val thumbnail = inputData.getString("thumbnail") ?: ""
        val duration = inputData.getInt("duration", 0)
        val ctx = applicationContext
        Settings.load(ctx)

        return try {
            setProgress(workDataOf("pct" to 0))
            val source = Extractor.audioSources(url, Settings.effectiveDownloadQuality, preferM4a = true).firstOrNull()
                ?: return Result.failure(workDataOf("error" to "No downloadable audio"))
            val dest = File(Storage.root(ctx), Storage.safeName(title, url, source.ext))
            var lastPct = -1
            val ok = FileDownloader.download(source.url, dest, isCancelled = { isStopped }) { read, total ->
                val pct = if (total > 0) ((read * 100) / total).toInt().coerceIn(0, 100) else -1
                if (pct != lastPct) {
                    lastPct = pct
                    setProgressAsync(workDataOf("pct" to pct))
                }
            }
            if (!ok) {
                return if (isStopped) Result.failure()
                else if (runAttemptCount < 2) Result.retry()
                else Result.failure(workDataOf("error" to "Download failed"))
            }
            val coverFile = File(Storage.covers(ctx), dest.nameWithoutExtension + ".jpg")
            val cover = if (thumbnail.startsWith("http") && Covers.save(thumbnail, coverFile)) coverFile.absolutePath else null
            MusicDb.get(ctx).upsertTrack(
                path = dest.absolutePath,
                title = title,
                artist = artist,
                cover = cover ?: thumbnail,
                duration = duration,
                sourceUrl = url
            )
            AppState.onLibraryChanged(ctx)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (runAttemptCount < 2) Result.retry()
            else Result.failure(workDataOf("error" to (e.message ?: e.javaClass.simpleName).take(80)))
        }
    }
}
