package io.github.reeltinee.app.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil

/**
 * The decoders the player tries, in Android's order, except that the Android emulator's
 * host-backed decoders (`c2.goldfish.*`) go last: on an emulator without a host GPU they
 * start, then fail on the first frame, while the software decoder after them plays. Real
 * devices have no goldfish decoders, so their order is unchanged.
 */
@OptIn(UnstableApi::class)
object Codecs {
    val selector = MediaCodecSelector { mime, secure, tunneling ->
        MediaCodecUtil.getDecoderInfos(mime, secure, tunneling).sortedBy { isEmulatorHost(it.name) }
    }

    fun isEmulatorHost(name: String) = name.startsWith("c2.goldfish.") || name.startsWith("OMX.google.goldfish.")
}
