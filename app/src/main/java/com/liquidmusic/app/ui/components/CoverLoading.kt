package com.liquidmusic.app.ui.components

import android.graphics.Bitmap
import coil.intercept.Interceptor
import coil.request.ErrorResult
import coil.request.ImageResult
import coil.size.Dimension
import coil.size.Size
import coil.transform.Transformation
import coil.request.SuccessResult
import coil.network.HttpException
import com.liquidmusic.app.data.Covers

private object TrimBars : Transformation {
    override val cacheKey = "liquid-trim-bars"
    override suspend fun transform(input: Bitmap, size: Size): Bitmap = Covers.trimBars(input)
}

/**
 * Every cover in the app goes through this: it asks for a version big enough for
 * where it's shown, and falls back step by step to the original link.
 */
class SharpCoverInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String
        if (url == null || !url.startsWith("http")) return chain.proceed(chain.request)

        val target = listOf(chain.size.width, chain.size.height)
            .mapNotNull { (it as? Dimension.Pixels)?.px }
            .maxOrNull() ?: 1080

        var last: ImageResult? = null
        for (c in Covers.candidates(url, target)) {
            val builder = chain.request.newBuilder().data(c.url)
            if (c.trimBars) builder.transformations(TrimBars)
            // Trim from the full picture, otherwise the cut-off bars cost resolution.
            // (A request's size can only be changed through the chain.)
            val next = if (c.trimBars) chain.withSize(Size.ORIGINAL) else chain
            val result = next.proceed(builder.build())
            if (result is SuccessResult) return result
            val failure = (result as? ErrorResult)?.throwable
            if (failure is HttpException && failure.response.code == 404) Covers.missing.add(c.url)
            last = result
        }
        return last ?: chain.proceed(chain.request)
    }
}
