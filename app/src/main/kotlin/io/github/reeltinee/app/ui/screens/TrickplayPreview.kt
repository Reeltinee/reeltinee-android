package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Size
import coil3.toBitmap
import io.github.reeltinee.app.api.Ticket
import io.github.reeltinee.app.playback.TrickplayMath
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalServices
import kotlinx.coroutines.CancellationException

/** How many sheets stay in memory: the one in use and a neighbor on each side. */
private const val SHEETS_HELD = 3

/**
 * The picture for [positionMs] cropped from the ticket's trickplay sheets, with its time, drawn
 * just above the seek bar (a zero-height box, so showing it moves nothing). Sheets load as the
 * position needs them, the one wanted first and then its neighbors, and stop loading when this
 * leaves the screen. Nothing shows until the sheet is in.
 */
@Composable
fun TrickplayPreview(ticket: Ticket, positionMs: Long, durationMs: Long, modifier: Modifier = Modifier) {
    val t = ticket.trickplay ?: return
    if (t.width <= 0 || t.height <= 0 || durationMs <= 0) return
    val s = LocalServices.current
    val context = LocalContext.current
    val sheets = remember(ticket.id) { mutableStateMapOf<Int, ImageBitmap>() }
    val place = TrickplayMath.place(positionMs, t)
    LaunchedEffect(ticket.id, place.sheet) {
        for (n in TrickplayMath.sheetsNear(place.sheet, t)) {
            if (n in sheets) continue
            val bitmap = try {
                val request = ImageRequest.Builder(context)
                    .data(s.client.url(TrickplayMath.sheetPath(ticket.id, n)))
                    .size(Size.ORIGINAL)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .build()
                (s.images.execute(request) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (bitmap != null) {
                sheets[n] = bitmap
                TrickplayMath.evict(sheets.keys.toList(), place.sheet, SHEETS_HELD).forEach { sheets.remove(it) }
            }
        }
    }
    val sheet = sheets[place.sheet] ?: return
    val shownWidth = if (LocalPhone.current) 140.dp else 200.dp
    val shownHeight = shownWidth * t.height / t.width
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth().height(0.dp)) {
        val bar = with(density) { maxWidth.toPx() }
        val shown = with(density) { shownWidth.toPx() }
        val fraction = (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        val left = with(density) { TrickplayMath.left(bar * fraction, bar, shown).toDp() }
        Column(
            Modifier.wrapContentSize(Alignment.BottomStart, unbounded = true).offset(x = left, y = (-8).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Canvas(Modifier.size(shownWidth, shownHeight).clip(RoundedCornerShape(6.dp)).background(Color.Black)) {
                drawImage(
                    sheet,
                    srcOffset = IntOffset(place.x, place.y),
                    srcSize = IntSize(t.width, t.height),
                    dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                )
            }
            Text(
                Format.clock(positionMs), style = MaterialTheme.typography.labelLarge, color = Color.White,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
