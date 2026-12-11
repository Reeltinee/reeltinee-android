package io.github.reeltinee.app.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi

/**
 * The device's caption preferences (Settings → Accessibility → Caption preferences), copied out of
 * `CaptioningManager` so the mapping below runs without Android. Colors are ARGB; null is a color
 * the person left unset. [edgeType] uses `CaptionStyle`'s values (see [CaptionLook]).
 */
data class SystemCaptionStyle(
    val enabled: Boolean,
    val fontScale: Float = 1f,
    val foreground: Int? = null,
    val background: Int? = null,
    val window: Int? = null,
    val edgeType: Int = CaptionLook.EDGE_UNSPECIFIED,
    val edgeColor: Int? = null,
    val hasTypeface: Boolean = false,
) {
    companion object {
        /** Caption preferences turned off, or not readable: the app's own look. */
        val OFF = SystemCaptionStyle(enabled = false)
    }
}

/** One drawing of the subtitle text under the filled text: an outline, or a shadow. */
data class CaptionLayer(val outline: Boolean, val color: Int, val dx: Float = 0f, val dy: Float = 0f, val blur: Float = 0f)

/**
 * How the player draws text subtitles: [text] color, [lineBackground] behind each line, [box]
 * behind the whole block (rounded, padded), [layers] drawn under the text (outline or shadows),
 * and [scale] times the base text size. [systemFont] uses the device's caption typeface.
 */
data class CaptionLook(
    val text: Int,
    val lineBackground: Int,
    val box: Int,
    val layers: List<CaptionLayer>,
    val scale: Float,
    val systemFont: Boolean,
) {
    companion object {
        // CaptioningManager.CaptionStyle's edge types.
        const val EDGE_UNSPECIFIED = -1
        const val EDGE_NONE = 0
        const val EDGE_OUTLINE = 1
        const val EDGE_DROP_SHADOW = 2
        const val EDGE_RAISED = 3
        const val EDGE_DEPRESSED = 4

        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLACK = 0xFF000000.toInt()
        const val TRANSPARENT = 0

        /** The app's own look: white text on a 65% black rounded box, no edge. */
        val APP = CaptionLook(
            text = WHITE,
            lineBackground = TRANSPARENT,
            box = 0xA6000000.toInt(),
            layers = emptyList(),
            scale = 1f,
            systemFont = false,
        )

        /** Android's stock caption style: white on opaque black, no window, no edge, default font. */
        private fun isStock(s: SystemCaptionStyle): Boolean =
            (s.foreground == null || s.foreground == WHITE) &&
                (s.background == null || s.background == BLACK) &&
                (s.window == null || s.window == TRANSPARENT) &&
                (s.edgeType == EDGE_UNSPECIFIED || s.edgeType == EDGE_NONE) &&
                !s.hasTypeface

        /**
         * The look for [style]. Caption preferences off: the app's look (they only hint; whether
         * subtitles show stays the viewer's choice in the player). On with Android's stock style:
         * the app's look at the chosen size. Otherwise the chosen colors, edge, font and size; an
         * unset color keeps the app's.
         */
        fun from(style: SystemCaptionStyle): CaptionLook {
            if (!style.enabled) return APP
            val scale = style.fontScale.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.25f, 4f) ?: 1f
            if (isStock(style)) return APP.copy(scale = scale)
            // The person's background sits behind each line; with one chosen and no window, the
            // app's box would darken it, so the box takes the window color (clear when unset).
            val custom = style.background != null || style.window != null
            val text = style.foreground ?: APP.text
            val edge = style.edgeColor ?: BLACK
            return CaptionLook(
                text = text,
                lineBackground = style.background ?: TRANSPARENT,
                box = if (custom) style.window ?: TRANSPARENT else APP.box,
                layers = layers(style.edgeType, edge),
                scale = scale,
                systemFont = style.hasTypeface,
            )
        }

        /** What Media3's subtitle painter draws for each edge type, in density-independent units. */
        fun layers(edgeType: Int, edgeColor: Int): List<CaptionLayer> = when (edgeType) {
            EDGE_OUTLINE -> listOf(CaptionLayer(outline = true, color = edgeColor))
            EDGE_DROP_SHADOW -> listOf(CaptionLayer(outline = false, color = edgeColor, dx = 2f, dy = 2f, blur = 2f))
            EDGE_RAISED -> listOf(
                CaptionLayer(outline = false, color = WHITE, dx = -1f, dy = -1f, blur = 1f),
                CaptionLayer(outline = false, color = edgeColor, dx = 1f, dy = 1f, blur = 1f),
            )
            EDGE_DEPRESSED -> listOf(
                CaptionLayer(outline = false, color = edgeColor, dx = -1f, dy = -1f, blur = 1f),
                CaptionLayer(outline = false, color = WHITE, dx = 1f, dy = 1f, blur = 1f),
            )
            else -> emptyList()
        }
    }
}

/**
 * Subtitle brightness over HDR video (Settings → Subtitle brightness in HDR): white text at full brightness on an
 * HDR picture glares, so while HDR video plays on an HDR screen the text is dimmed to the chosen
 * share. The background and window stay as they are. On a screen without HDR the server
 * tone-maps the picture to SDR, so nothing changes there.
 */
object HdrSubtitles {
    /** The choices, in percent. */
    val CHOICES = listOf(100, 85, 70, 55)
    const val DEFAULT = 70

    /** A stored choice, or [DEFAULT] when it is missing or not one of [CHOICES]. */
    fun choice(stored: Int?): Int = stored?.takeIf { it in CHOICES } ?: DEFAULT

    /** Whether a video format's color transfer (Media3's `C.COLOR_TRANSFER_*`) is HDR: PQ or HLG. */
    @OptIn(UnstableApi::class)
    fun isHdr(colorTransfer: Int?): Boolean =
        colorTransfer == C.COLOR_TRANSFER_ST2084 || colorTransfer == C.COLOR_TRANSFER_HLG

    /** How bright subtitles draw, 0..1: [percent] while HDR video plays on an HDR screen, else full. */
    fun brightness(percent: Int, colorTransfer: Int?, screenHdr: Boolean): Float =
        if (screenHdr && isHdr(colorTransfer)) choice(percent) / 100f else 1f

    /** [color] (ARGB) with its red, green and blue scaled by [fraction]; alpha kept. */
    fun dim(color: Int, fraction: Float): Int {
        val f = fraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
        if (f == 1f) return color
        fun ch(shift: Int) = Math.round(((color ushr shift) and 0xFF) * f) shl shift
        return (color and 0xFF000000.toInt()) or ch(16) or ch(8) or ch(0)
    }

    /**
     * [look] at [fraction] brightness: the text and the outline or shadow layers drawn with it
     * (raised and depressed edges have a white highlight that would glare as well). The line
     * background and box stay as they are.
     */
    fun apply(look: CaptionLook, fraction: Float): CaptionLook {
        if (fraction >= 1f || !fraction.isFinite()) return look
        return look.copy(text = dim(look.text, fraction), layers = look.layers.map { it.copy(color = dim(it.color, fraction)) })
    }
}
