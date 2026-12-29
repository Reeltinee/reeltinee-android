package io.github.reeltinee.app.ui

import android.content.Context
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import io.github.reeltinee.app.api.ReeltineeClient

internal fun buildPlatformImageLoader(context: Context, client: ReeltineeClient, reduceMotion: Boolean): ImageLoader =
    ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { client.http })) }
        .crossfade(!reduceMotion)
        .build()
