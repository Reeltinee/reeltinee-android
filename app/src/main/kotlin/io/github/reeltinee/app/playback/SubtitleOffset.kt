package io.github.reeltinee.app.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.text.TextOutput
import java.util.ArrayList

/**
 * Media3 has no setting for a subtitle delay, so the text renderers are asked for
 * their cues at a shifted time: the player's clock minus [offsetMs]. Only text
 * tracks go through them; burned-in or picture subtitles are not shifted.
 */
@UnstableApi
class SubtitleOffsetRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    /** Written on the main thread, read by the playback thread. */
    @Volatile var offsetMs: Long = 0

    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>,
    ) {
        val before = out.size
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
        for (i in before until out.size) {
            val r = out[i]
            if (r.trackType == C.TRACK_TYPE_TEXT) out[i] = object : ForwardingRenderer(r) {
                override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
                    super.render(SubtitleTiming.renderPositionUs(positionUs, offsetMs), elapsedRealtimeUs)
                }
            }
        }
    }
}
