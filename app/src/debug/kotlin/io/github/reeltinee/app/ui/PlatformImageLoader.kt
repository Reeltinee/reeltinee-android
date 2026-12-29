package io.github.reeltinee.app.ui

import android.content.Context
import coil3.EventListener
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import io.github.reeltinee.app.api.ReeltineeClient
import java.util.concurrent.atomic.AtomicInteger

/**
 * Debug-only tracker for active Coil image requests so screenshot tests can wait deterministically
 * for images and disable wall-clock crossfades without shipping any hook in release builds.
 */
internal object ImageLoadTracker {
    @Volatile var crossfadeAllowed: Boolean = true
    val inFlight = AtomicInteger(0)
    @Volatile var onLoaded: ((ImageRequest) -> Unit)? = null
}

internal fun buildPlatformImageLoader(context: Context, client: ReeltineeClient, reduceMotion: Boolean): ImageLoader {
    val useCrossfade = !reduceMotion && ImageLoadTracker.crossfadeAllowed
    return ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { client.http })) }
        .crossfade(useCrossfade)
        .eventListener(
            object : EventListener() {
                override fun onStart(request: ImageRequest) {
                    ImageLoadTracker.inFlight.incrementAndGet()
                }
                override fun onSuccess(request: ImageRequest, result: SuccessResult) {
                    ImageLoadTracker.onLoaded?.invoke(request)
                    ImageLoadTracker.inFlight.updateAndGet { (it - 1).coerceAtLeast(0) }
                }
                override fun onError(request: ImageRequest, result: ErrorResult) {
                    ImageLoadTracker.inFlight.updateAndGet { (it - 1).coerceAtLeast(0) }
                }
                override fun onCancel(request: ImageRequest) {
                    ImageLoadTracker.inFlight.updateAndGet { (it - 1).coerceAtLeast(0) }
                }
            },
        )
        .build()
}
