package com.liquidmusic.app.data

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

object Http {
    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36"

    /** One shared client = one connection pool for the whole app. */
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
        .build()
}

/** Downloads files to disk; parallel ranged download when the server supports it. */
object FileDownloader {

    private fun request(url: String, range: String? = null): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", Http.MOBILE_UA)
            .header("Accept", "*/*")
            .header("Referer", "https://www.youtube.com/")
            .apply { if (range != null) header("Range", "bytes=$range") }
            .build()

    /**
     * Downloads [url] into [dest]. Writes to a temporary ".part" file and only
     * renames it into place on success, so a failed download never leaves a
     * broken file behind. Returns true on success.
     */
    fun download(
        url: String,
        dest: File,
        isCancelled: () -> Boolean = { false },
        onProgress: ((read: Long, total: Long) -> Unit)? = null
    ): Boolean {
        dest.parentFile?.mkdirs()
        val part = File(dest.parentFile, dest.name + ".part")
        part.delete()
        val ok = try {
            val (total, ranges) = probe(url)
            if (ranges && total > 1024 * 1024) {
                parallel(url, part, total, isCancelled, onProgress) ||
                    single(url, part, isCancelled, onProgress)
            } else {
                single(url, part, isCancelled, onProgress)
            }
        } catch (e: Exception) {
            false
        }
        if (!ok || isCancelled() || part.length() < 1000) {
            part.delete()
            return false
        }
        dest.delete()
        return part.renameTo(dest)
    }

    /** Returns (total length, server honours Range). */
    private fun probe(url: String): Pair<Long, Boolean> =
        Http.client.newCall(request(url, "0-0")).execute().use { resp ->
            if (resp.code == 206) {
                val total = resp.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: -1L
                total to (total > 0)
            } else {
                (resp.body?.contentLength() ?: -1L) to false
            }
        }

    private fun parallel(
        url: String,
        part: File,
        total: Long,
        isCancelled: () -> Boolean,
        onProgress: ((Long, Long) -> Unit)?
    ): Boolean {
        val chunks = 4
        val chunkSize = (total + chunks - 1) / chunks
        val pieces = (0 until chunks).map { File(part.parentFile, "${part.name}.$it") }
        val downloaded = AtomicLong(0)
        val lastReport = AtomicLong(0)
        val executor = Executors.newFixedThreadPool(chunks)
        try {
            val futures = (0 until chunks).map { i ->
                executor.submit<Boolean> {
                    val start = i * chunkSize
                    val end = minOf(start + chunkSize - 1, total - 1)
                    if (start > end) return@submit true
                    Http.client.newCall(request(url, "$start-$end")).execute().use { resp ->
                        // Must be a partial response: a 200 would be the whole file and corrupt the result.
                        if (resp.code != 206) return@submit false
                        val body = resp.body ?: return@submit false
                        body.byteStream().use { input ->
                            pieces[i].outputStream().use { out ->
                                val buf = ByteArray(64 * 1024)
                                var written = 0L
                                while (true) {
                                    if (isCancelled()) return@submit false
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    written += n
                                    val soFar = downloaded.addAndGet(n.toLong())
                                    val prev = lastReport.get()
                                    if (onProgress != null && soFar - prev >= 128 * 1024 && lastReport.compareAndSet(prev, soFar)) {
                                        onProgress(soFar, total)
                                    }
                                }
                                written == end - start + 1
                            }
                        }
                    }
                }
            }
            val ok = futures.all { f -> runCatching { f.get(5, TimeUnit.MINUTES) }.getOrDefault(false) }
            if (!ok) return false
            part.outputStream().use { out ->
                pieces.forEach { p -> p.inputStream().use { it.copyTo(out) } }
            }
            onProgress?.invoke(total, total)
            return part.length() == total
        } finally {
            executor.shutdownNow()
            pieces.forEach { it.delete() }
        }
    }

    private fun single(
        url: String,
        part: File,
        isCancelled: () -> Boolean,
        onProgress: ((Long, Long) -> Unit)?
    ): Boolean =
        Http.client.newCall(request(url)).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: return false
            val total = body.contentLength()
            body.byteStream().use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var read = 0L
                    var last = 0L
                    while (true) {
                        if (isCancelled()) return false
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (onProgress != null && read - last >= 128 * 1024) {
                            last = read
                            onProgress(read, if (total > 0) total else read)
                        }
                    }
                    onProgress?.invoke(read, if (total > 0) total else read)
                    total <= 0 || read == total
                }
            }
        }

    /** Saves a cover image next to the downloads (not in cache, so it isn't wiped). */
    fun downloadCover(coverDir: File, url: String, name: String): String? = try {
        Http.client.newCall(Request.Builder().url(url).header("User-Agent", Http.MOBILE_UA).build()).execute().use { resp ->
            val body = resp.body
            if (!resp.isSuccessful || body == null) return null
            val file = File(coverDir, name)
            file.outputStream().use { out -> body.byteStream().copyTo(out) }
            if (file.length() > 100) file.absolutePath else { file.delete(); null }
        }
    } catch (e: Exception) {
        null
    }
}
