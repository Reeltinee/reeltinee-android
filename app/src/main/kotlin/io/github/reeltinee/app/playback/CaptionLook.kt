package io.github.reeltinee.app.playback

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
