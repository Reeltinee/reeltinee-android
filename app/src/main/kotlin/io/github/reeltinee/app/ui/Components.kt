package io.github.reeltinee.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.crossfade
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.ReeltineeClient
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The client every screen talks to, and an image loader that sends its token to the server only. */
class Services(val client: ReeltineeClient, val images: ImageLoader)

val LocalServices = staticCompositionLocalOf<Services> { error("no services") }

@Composable
fun ProvideServices(client: ReeltineeClient, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val services = remember(client) {
        val loader = ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { client.http })) }
            .crossfade(true)
            .build()
        Services(client, loader)
    }
    CompositionLocalProvider(LocalServices provides services, content = content)
}

/** A picture by the path the server gave; nothing while there's none. */
@Composable
fun RemoteImage(path: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    if (path.isNullOrEmpty()) return
    val s = LocalServices.current
    val context = LocalContext.current
    AsyncImage(
        model = remember(path) { ImageRequest.Builder(context).data(s.client.url(path)).build() },
        imageLoader = s.images,
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier,
    )
}

/** The focus treatment every card shares: Google TV's lift, a cream outline and a soft glow. */
@Composable
fun cardBorder(shape: RoundedCornerShape) =
    CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, LocalBrand.current.focus), shape = shape))

@Composable
fun cardGlow() = CardDefaults.glow(focusedGlow = Glow(LocalBrand.current.focus.copy(alpha = 0.35f), 12.dp))

val PosterShape = RoundedCornerShape(12.dp)
val WideShape = RoundedCornerShape(12.dp)

@Composable
fun PosterCard(item: LibraryItem, onClick: () -> Unit, onFocus: () -> Unit, modifier: Modifier = Modifier, width: Dp = 120.dp) {
    val brand = LocalBrand.current
    Card(
        onClick = onClick,
        modifier = modifier.width(width).aspectRatio(2f / 3f).onFocusChanged { if (it.isFocused) onFocus() },
        shape = CardDefaults.shape(PosterShape),
        colors = CardDefaults.colors(containerColor = brand.surface),
        scale = CardDefaults.scale(focusedScale = 1.1f),
        border = cardBorder(PosterShape),
        glow = cardGlow(),
    ) {
        Box(Modifier.fillMaxSize()) {
            Text(
                item.title, style = MaterialTheme.typography.titleSmall, color = brand.textMuted,
                modifier = Modifier.align(Alignment.Center).padding(12.dp), maxLines = 3,
            )
            RemoteImage(item.image, Modifier.fillMaxSize())
            item.watched?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
        }
    }
}

/** A 16:9 card with its title under it: continue watching, episodes, channels on now. */
@Composable
fun WideCard(
    title: String,
    subtitle: String?,
    image: String?,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 200.dp,
    progress: Float? = null,
    badge: String? = null,
    logo: String? = null,
) {
    val brand = LocalBrand.current
    Column(modifier.width(width)) {
        Card(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).onFocusChanged { if (it.isFocused) onFocus() },
            shape = CardDefaults.shape(WideShape),
            colors = CardDefaults.colors(containerColor = brand.surface),
            scale = CardDefaults.scale(focusedScale = 1.1f),
            border = cardBorder(WideShape),
            glow = cardGlow(),
        ) {
            Box(Modifier.fillMaxSize()) {
                RemoteImage(image, Modifier.fillMaxSize())
                if (logo != null) {
                    Box(
                        Modifier.align(Alignment.BottomStart).padding(8.dp).size(56.dp, 36.dp)
                            .clip(RoundedCornerShape(6.dp)).background(brand.background.copy(alpha = 0.85f)),
                    ) { RemoteImage(logo, Modifier.fillMaxSize().padding(4.dp), ContentScale.Fit) }
                }
                if (badge != null) LiveBadge(badge, Modifier.align(Alignment.TopStart).padding(8.dp))
                progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun LiveBadge(text: String = "LIVE", modifier: Modifier = Modifier) {
    val brand = LocalBrand.current
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = brand.liveText,
        modifier = modifier.clip(RoundedCornerShape(4.dp)).background(brand.live).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) {
    val brand = LocalBrand.current
    Box(modifier.fillMaxWidth().height(4.dp).background(brand.background.copy(alpha = 0.6f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(brand.progress))
    }
}

/** A titled row of cards, Google TV's shelf. */
@Composable
fun Shelf(title: String, modifier: Modifier = Modifier, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(modifier) {
        Text(
            title, style = MaterialTheme.typography.titleMedium, color = LocalBrand.current.text,
            modifier = Modifier.padding(start = Gutter, bottom = 12.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = Gutter, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            content = content,
        )
    }
}

val Gutter = 48.dp

/** The focused title's art behind a screen, fading into the background left and down. */
@Composable
fun Backdrop(image: String?, modifier: Modifier = Modifier, heightFraction: Float = 0.72f) {
    val bg = LocalBrand.current.background
    Box(modifier.fillMaxSize()) {
        Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.78f).fillMaxHeight(heightFraction)) {
            RemoteImage(image, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to bg, 0.45f to bg.copy(alpha = 0.55f), 1f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to bg)))
        }
    }
}

object Format {
    private val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

    fun time(t: Instant): String = time.format(t.atZone(ZoneId.systemDefault()))

    fun span(a: Instant, b: Instant) = "${time(a)} – ${time(b)}"

    fun minutes(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
    }

    fun clock(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    fun rating(imdb: Double?): String? = imdb?.takeIf { it > 0 }?.let { "IMDb %.1f".format(it) }
}

@Composable
fun Centered(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = LocalBrand.current.textMuted)
    }
}

