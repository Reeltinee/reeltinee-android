package io.github.reeltinee.app.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.view.accessibility.CaptioningManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.tv.material3.Text
import io.github.reeltinee.app.playback.CaptionLook
import io.github.reeltinee.app.playback.SystemCaptionStyle

/** The device's caption preferences and typeface, read now. */
private fun readCaptions(context: Context): Pair<SystemCaptionStyle, Typeface?> {
    val manager = context.getSystemService(CaptioningManager::class.java) ?: return SystemCaptionStyle.OFF to null
    return runCatching {
        val s = manager.userStyle
        val typeface = s.typeface
        SystemCaptionStyle(
            enabled = manager.isEnabled,
            fontScale = manager.fontScale,
            foreground = s.foregroundColor.takeIf { s.hasForegroundColor() },
            background = s.backgroundColor.takeIf { s.hasBackgroundColor() },
            window = s.windowColor.takeIf { s.hasWindowColor() },
            edgeType = if (s.hasEdgeType()) s.edgeType else CaptionLook.EDGE_UNSPECIFIED,
            edgeColor = s.edgeColor.takeIf { s.hasEdgeColor() },
            hasTypeface = typeface != null,
        ) to typeface
    }.getOrElse { SystemCaptionStyle.OFF to null }
}

/** How subtitles look now; follows Caption preferences while the player is open. */
@Composable
internal fun rememberCaptionLook(): Pair<CaptionLook, Typeface?> {
    val context = LocalContext.current
    var current by remember { mutableStateOf(readCaptions(context)) }
    DisposableEffect(context) {
        val manager = context.getSystemService(CaptioningManager::class.java)
        val listener = object : CaptioningManager.CaptioningChangeListener() {
            override fun onEnabledChanged(enabled: Boolean) { current = readCaptions(context) }
            override fun onUserStyleChanged(userStyle: CaptioningManager.CaptionStyle) { current = readCaptions(context) }
            override fun onFontScaleChanged(fontScale: Float) { current = readCaptions(context) }
        }
        current = readCaptions(context)
        manager?.addCaptioningChangeListener(listener)
        onDispose { manager?.removeCaptioningChangeListener(listener) }
    }
    val (style, typeface) = current
    val look = remember(style) { CaptionLook.from(style) }
    return look to typeface.takeIf { look.systemFont }
}

/** Text subtitles in [look]: the box, then each outline or shadow, then the text on top. */
@Composable
internal fun CaptionText(text: String, look: CaptionLook, typeface: Typeface?, base: TextStyle, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val sized = base.copy(
        fontSize = if (base.fontSize.isSpecified) base.fontSize * look.scale else base.fontSize,
        lineHeight = if (base.lineHeight.isSpecified) base.lineHeight * look.scale else base.lineHeight,
        textAlign = TextAlign.Center,
        fontFamily = typeface?.let { FontFamily(it) } ?: base.fontFamily,
    )
    val lineBackground = Color(look.lineBackground)
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(Color(look.box)).padding(horizontal = 12.dp, vertical = 4.dp)) {
        look.layers.forEachIndexed { i, layer ->
            val px = { v: Float -> with(density) { v.dp.toPx() } }
            val bg = if (i == 0) lineBackground else Color.Transparent
            val style = if (layer.outline) {
                sized.copy(color = Color(layer.color), background = bg, drawStyle = Stroke(width = px(2f) * look.scale, join = StrokeJoin.Round))
            } else {
                sized.copy(color = Color(look.text), background = bg, shadow = Shadow(Color(layer.color), Offset(px(layer.dx), px(layer.dy)), px(layer.blur)))
            }
            Text(text, style = style)
        }
        val top = if (look.layers.isEmpty()) lineBackground else Color.Transparent
        Text(text, style = sized.copy(color = Color(look.text), background = top))
    }
}
