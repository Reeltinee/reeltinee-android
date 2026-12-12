package io.github.reeltinee.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import coil3.size.Precision
import io.github.reeltinee.app.api.scheduledBy
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.ui.screens.HomeModel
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
fun RemoteImage(
    path: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    /** Show it only once it has loaded and measured landscape: a poster stays hidden. */
    landscapeOnly: Boolean = false,
    /**
     * The size to decode it at, in pixels (ArtSize): the size it's drawn at, so a card never
     * holds a backdrop-sized bitmap, and the same request as [prefetchArt]'s, so a prefetched
     * picture comes from the memory cache as the card scrolls in.
     */
    size: ArtSize? = null,
) {
    if (path.isNullOrEmpty()) return
    val s = LocalServices.current
    val context = LocalContext.current
    var shown by remember(path, landscapeOnly) { mutableStateOf(!landscapeOnly) }
    AsyncImage(
        model = remember(path, size) { artRequest(context, s, path, size) },
        imageLoader = s.images,
        contentDescription = null,
        contentScale = contentScale,
        onSuccess = if (landscapeOnly) { st -> shown = HomeModel.isLandscape(st.result.image.width, st.result.image.height) } else null,
        modifier = modifier.alpha(if (shown) 1f else 0f),
    )
}

/** Decode sizes in pixels for the art each card draws (cards are a fixed width on a 1080p TV, 2 px a dp). */
enum class ArtSize(val width: Int, val height: Int) {
    Poster(300, 450),
    Wide(480, 270),
    Logo(160, 100),
    /** A Favorite channels logo tile's inside (a 160 dp tile less its padding). */
    Tile(270, 150),
    /** A round cast photo on a title page. */
    Face(180, 180),
    /** A title page's logo art, drawn as its title. */
    TitleLogo(840, 240),
    Backdrop(1280, 720),
}

private fun artRequest(context: android.content.Context, s: Services, path: String, size: ArtSize?): ImageRequest =
    ImageRequest.Builder(context).data(s.client.url(path)).apply {
        if (size != null) size(size.width, size.height).precision(Precision.INEXACT)
    }.build()

/** A request for a square picture [px] pixels a side (a team logo the server already scaled), as [prefetchSquare] makes it. */
fun squareRequest(context: android.content.Context, s: Services, path: String, px: Int): ImageRequest =
    ImageRequest.Builder(context).data(s.client.url(path)).size(px, px).precision(Precision.INEXACT).build()

/** Starts loading square pictures (team logos) into the image cache, each at the size its path asks for. */
fun prefetchSquare(context: android.content.Context, s: Services, paths: List<Pair<String, Int>>) {
    for ((p, px) in paths) s.images.enqueue(squareRequest(context, s, p, px))
}

/**
 * Starts loading [paths] at [size] into the image cache before their cards scroll into view,
 * so nothing loads while a held D-pad runs along a row. Coil drops a request already in flight
 * or cached for the same picture and size.
 */
fun prefetchArt(context: android.content.Context, s: Services, paths: List<String?>, size: ArtSize) {
    for (p in paths) if (!p.isNullOrEmpty()) s.images.enqueue(artRequest(context, s, p, size))
}

/**
 * The focus treatment every card shares (Fjord parity, section C): a thin cream outline only.
 * Focus never changes a card's size, so a row never lays out again as it moves,
 * and there is no glow, whose blur redrew the card and its neighbors on every move. No lift
 * either: a layer's translation moves the card's focus bounds, and Down then picked the
 * unlifted card beside it instead of the row below.
 */
@Composable
fun cardBorder(shape: RoundedCornerShape) =
    CardDefaults.border(focusedBorder = Border(BorderStroke(2.dp, LocalBrand.current.focus), shape = shape))

@Composable
fun cardGlow() = CardDefaults.glow(focusedGlow = Glow(Color.Transparent, 0.dp))

/** No scale on focus: see [cardBorder]. */
@Composable
fun cardScale() = CardDefaults.scale(focusedScale = 1f)

val PosterShape = RoundedCornerShape(12.dp)
val WideShape = RoundedCornerShape(12.dp)

@Composable
fun PosterCard(
    item: LibraryItem, onClick: () -> Unit, onFocus: () -> Unit, modifier: Modifier = Modifier, width: Dp = 120.dp,
    /** The remote's long press of OK: a card's secondary action. */
    onLongClick: (() -> Unit)? = null,
) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.width(width).aspectRatio(2f / 3f).tap(onClick).onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) onFocus()
        },
        shape = CardDefaults.shape(PosterShape),
        colors = CardDefaults.colors(containerColor = brand.surface),
        scale = cardScale(),
        border = cardBorder(PosterShape),
        glow = cardGlow(),
    ) {
        Box(Modifier.fillMaxSize()) {
            Text(
                item.title, style = MaterialTheme.typography.titleSmall, color = brand.textMuted,
                modifier = Modifier.align(Alignment.Center).padding(12.dp), maxLines = 3,
            )
            RemoteImage(item.image, Modifier.fillMaxSize(), size = ArtSize.Poster)
            if (item.streams == true) LiveBadge("STREAM", Modifier.align(Alignment.TopStart).padding(6.dp), live = false)
            scheduledBy(item.owner, item.mine)?.let {
                Text(
                    it, color = brand.text, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(brand.surface).padding(6.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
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
    /** A LIVE badge in the live color; false gives a quieter label (RESUME, NEXT EPISODE). */
    badgeLive: Boolean = true,
    /** The bar's color: airtime differs from the viewer's own progress. */
    progressColor: Color? = null,
    /** [image] may be a poster: show it only if it measures landscape. */
    imageLandscapeOnly: Boolean = false,
    attribution: String? = null,
    /**
     * The title and lines under the card. A row of cards leaves them out and shows the focused
     * card's once, under the row (RowCaption): text on every card is drawn again as focus moves.
     */
    captions: Boolean = true,
) {
    val brand = LocalBrand.current
    // A long title or line scrolls on the focused card instead of being cut off
    // ("Blade Runner 2099 · S1 · E3 · Hades").
    var focused by remember { mutableStateOf(false) }
    Column(modifier.width(width)) {
        Card(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).tap(onClick).onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            },
            shape = CardDefaults.shape(WideShape),
            colors = CardDefaults.colors(containerColor = brand.surface),
            scale = cardScale(),
            border = cardBorder(WideShape),
            glow = cardGlow(),
        ) {
            Box(Modifier.fillMaxSize()) {
                RemoteImage(image, Modifier.fillMaxSize(), landscapeOnly = imageLandscapeOnly, size = ArtSize.Wide)
                if (logo != null) {
                    Box(
                        Modifier.align(Alignment.BottomStart).padding(8.dp).size(56.dp, 36.dp)
                            .clip(RoundedCornerShape(6.dp)).background(brand.background.copy(alpha = 0.85f)),
                    ) { RemoteImage(logo, Modifier.fillMaxSize().padding(4.dp), ContentScale.Fit, size = ArtSize.Logo) }
                }
                if (badge != null) LiveBadge(badge, Modifier.align(Alignment.TopStart).padding(8.dp), live = badgeLive)
                progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter), progressColor) }
            }
        }
        if (!captions) return@Column
        Spacer(Modifier.height(10.dp))
        CardLine(title, focused, MaterialTheme.typography.titleSmall, brand.text)
        if (subtitle != null) CardLine(subtitle, focused, MaterialTheme.typography.bodySmall, brand.textMuted)
        if (attribution != null) CardLine(attribution, focused, MaterialTheme.typography.bodySmall, brand.textMuted)
    }
}

/** What a row says once about its focused card: a title and a line. */
@androidx.compose.runtime.Immutable
data class Caption(val title: String, val line: String? = null)

/**
 * The focused card's title and line, once under its row (Fjord parity, section C). It keeps
 * its height whatever it says, so the rows under it never move; it reads [caption] itself, so
 * a focus move redraws only this line.
 */
@Composable
fun RowCaption(caption: () -> Caption?, modifier: Modifier = Modifier) {
    val brand = LocalBrand.current
    Column(modifier.fillMaxWidth().height(44.dp).padding(start = Gutter, end = Gutter)) {
        val c = caption() ?: return@Column
        Text(c.title, style = MaterialTheme.typography.titleSmall, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        c.line?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** One line under a card: cut off with an ellipsis, or scrolling while the card has focus. */
@Composable
private fun CardLine(text: String, focused: Boolean, style: androidx.compose.ui.text.TextStyle, color: Color) {
    if (focused) {
        Text(text, style = style, color = color, maxLines = 1, softWrap = false,
            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1200))
    } else {
        Text(text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun LiveBadge(text: String = "LIVE", modifier: Modifier = Modifier, live: Boolean = true) {
    val brand = LocalBrand.current
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = if (live) brand.liveText else brand.text,
        modifier = modifier.clip(RoundedCornerShape(4.dp)).background(if (live) brand.live else brand.background.copy(alpha = 0.8f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, color: Color? = null) {
    val brand = LocalBrand.current
    Box(modifier.fillMaxWidth().height(4.dp).background(brand.background.copy(alpha = 0.6f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(color ?: brand.progress))
    }
}

/**
 * A titled row of cards, Google TV's shelf. [caption], when given, is the focused card's line
 * under the row (RowCaption); [art] and [artSize], the row's pictures to load ahead of the cards.
 */
@Composable
fun Shelf(
    title: String,
    modifier: Modifier = Modifier,
    caption: (() -> Caption?)? = null,
    art: List<String?> = emptyList(),
    artSize: ArtSize = ArtSize.Poster,
    /** How many the row holds, beside its title ("Trending now 12"). */
    count: Int? = null,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    if (art.isNotEmpty()) {
        val s = LocalServices.current
        val context = LocalContext.current
        androidx.compose.runtime.LaunchedEffect(art, artSize) { prefetchArt(context, s, art, artSize) }
    }
    Column(modifier) {
        Row(Modifier.padding(start = Gutter, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = LocalBrand.current.text)
            if (count != null) {
                Spacer(Modifier.width(10.dp))
                Text(count.toString(), style = MaterialTheme.typography.titleSmall, color = LocalBrand.current.textMuted, modifier = Modifier.testTag("shelf.count.$title"))
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = Gutter, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            content = content,
        )
        if (caption != null) RowCaption(caption)
    }
}

/** The focused title's art behind a screen, fading into the background left and down. */
@Composable
fun Backdrop(image: String?, modifier: Modifier = Modifier, heightFraction: Float = 0.72f) {
    val bg = LocalBrand.current.background
    Box(modifier.fillMaxSize()) {
        Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.78f).fillMaxHeight(heightFraction)) {
            RemoteImage(image, Modifier.fillMaxSize(), size = ArtSize.Backdrop)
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

