package io.github.reeltinee.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.scheduledBy

/** Shared transition values exposed by [PlaceStage] so TV split places glide their own header title. */
@Immutable
data class PlaceTransitionState(
    val originRect: Rect?,
    val progress: () -> Float,
)

val LocalPlaceTransition = compositionLocalOf<PlaceTransitionState?> { null }

/** One tab or kind word along the top of a place page. */
@Immutable
data class PlaceTab(val key: String, val label: String)

/** Content shown in the fixed-width right side panel on TV place pages. */
@Immutable
data class SidePanelInfo(
    val key: String,
    val title: String,
    val wideImage: String?,
    val logo: String? = null,
    val why: String? = null,
    val facts: String? = null,
    val overview: String? = null,
    val landscapeOnly: Boolean = false,
)

/** Standard Color Tiles fact formatting for side panels and title pages. */
object TitleFacts {
    fun of(
        year: Int?,
        runtimeSeconds: Long? = null,
        episodeCount: Int? = null,
        genres: List<String>? = null,
        director: String? = null,
        imdb: Double? = null,
    ): String? {
        val length = when {
            runtimeSeconds != null && runtimeSeconds > 0 -> Format.minutes(runtimeSeconds * 1000)
            episodeCount != null && episodeCount > 0 -> if (episodeCount == 1) "1 episode" else "$episodeCount episodes"
            else -> null
        }
        val genreText = genres?.take(2)?.filter { it.isNotBlank() }?.joinToString(", ")?.ifEmpty { null }
        return listOfNotNull(
            year?.toString(),
            length,
            genreText,
            director?.takeIf { it.isNotBlank() },
            Format.rating(imdb),
        ).joinToString(" · ").ifEmpty { null }
    }
}

/**
 * TV split layout for a Color Tiles place: flat tile-color field, place name and tabs on the top
 * left above the scrolling wall, a fixed 305 dp darkened right side panel that never moves the wall,
 * and one [SlidingFocusOverlay] over the entire place.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvPlaceWallScaffold(
    title: String,
    background: Color,
    tabs: List<PlaceTab> = emptyList(),
    selectedTab: String? = null,
    onSelectTab: ((String) -> Unit)? = null,
    tabsFocusRequester: FocusRequester? = null,
    wallFocusRequester: FocusRequester? = null,
    trailingAction: (@Composable (FocusFrameState) -> Unit)? = null,
    panel: SidePanelInfo?,
    emptyPanelText: String? = null,
    wall: @Composable (FocusFrameState) -> Unit,
) {
    val brand = LocalBrand.current
    val context = LocalContext.current
    val reduceMotion = remember(context) { isReduceMotion(context) }
    val density = LocalDensity.current
    val transition = LocalPlaceTransition.current
    val focusFrame = remember { FocusFrameState() }
    val covered = LocalCovered.current

    val tileTitlePadX = with(density) { 16.dp.toPx() }
    val tileTitlePadY = with(density) { 11.dp.toPx() }
    val pageTitleX = with(density) { 36.dp.toPx() }
    val pageTitleY = with(density) { 26.dp.toPx() }
    val panelSlidePx = with(density) { 60.dp.toPx() }

    CompositionLocalProvider(LocalFocusFrame provides focusFrame) {
        Box(
            Modifier
                .fillMaxSize()
                .background(background)
                .onGloballyPositioned { focusFrame.setHost(it) },
        ) {
            Row(Modifier.fillMaxSize()) {
                // Left side: header (title + kinds/tabs + optional Filter) and the scrolling wall.
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 36.dp, end = 18.dp, top = 26.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            fontFamily = BricolageDisplay,
                            fontWeight = FontWeight.Bold,
                            fontSize = 32.sp,
                            letterSpacing = (-0.015).em,
                            color = brand.text,
                            maxLines = 1,
                            modifier = Modifier
                                .zIndex(2f)
                                .graphicsLayer {
                                    val tr = transition ?: return@graphicsLayer
                                    val r = tr.originRect ?: return@graphicsLayer
                                    val p = tr.progress()
                                    if (p < 0.999f) {
                                        val q = 1f - p
                                        translationX = (r.left + tileTitlePadX - pageTitleX) * q
                                        translationY = (r.top + tileTitlePadY - pageTitleY) * q
                                    }
                                }
                                .testTag("place.title"),
                        )
                        if (tabs.isNotEmpty() && onSelectTab != null) {
                            Spacer(Modifier.width(22.dp))
                            val tabRowMod = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val tr = transition ?: return@graphicsLayer
                                    val p = tr.progress()
                                    alpha = if (p >= 0.999f) 1f else ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
                                }
                                .focusGroup()
                                .focusRestorer()
                                .focusProperties {
                                    down = wallFocusRequester ?: FocusRequester.Cancel
                                }
                            Box(Modifier.weight(1f)) {
                                LazyRow(
                                    modifier = tabRowMod.testTag("place.tabs"),
                                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                                    contentPadding = PaddingValues(end = if (trailingAction != null) 44.dp else 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    items(tabs, key = { it.key }) { tab ->
                                        val active = tab.key == selectedTab
                                        val reqMod = if (active && tabsFocusRequester != null) {
                                            Modifier.focusRequester(tabsFocusRequester)
                                        } else {
                                            Modifier
                                        }
                                        PlaceWordTab(
                                            label = tab.label,
                                            selected = active,
                                            phone = false,
                                            onClick = { onSelectTab(tab.key) },
                                            modifier = reqMod
                                                .focusFrameTarget("tab.${tab.key}", 6.dp, focusFrame)
                                                .testTag("place.tab.${tab.key}"),
                                        )
                                    }
                                }
                                // Fade overflowing tab labels cleanly into the flat place ground before Filter.
                                Box(
                                    Modifier
                                        .align(Alignment.CenterEnd)
                                        .width(44.dp)
                                        .height(34.dp)
                                        .background(
                                            Brush.horizontalGradient(
                                                0f to background.copy(alpha = 0f),
                                                0.75f to background,
                                                1f to background,
                                            ),
                                        ),
                                )
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (trailingAction != null) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier.graphicsLayer {
                                    val tr = transition ?: return@graphicsLayer
                                    val p = tr.progress()
                                    alpha = if (p >= 0.999f) 1f else ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
                                },
                            ) {
                                trailingAction(focusFrame)
                            }
                        }
                    }

                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .graphicsLayer {
                                val tr = transition ?: return@graphicsLayer
                                val p = tr.progress()
                                if (p < 0.999f) {
                                    val z = ((p - 0.50f) / 0.50f).coerceIn(0f, 1f)
                                    alpha = z
                                    translationY = (1f - z) * 28f
                                }
                            },
                    ) {
                        // The TV pivot can fall between pixels. Lazy grid rows are placed at whole
                        // pixels, so chasing the fractional remainder can move a row back and forth.
                        val pivot = LocalBringIntoViewSpec.current
                        val scroll = remember(pivot) {
                            object : BringIntoViewSpec {
                                override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                                    val distance = pivot.calculateScrollDistance(offset, size, containerSize)
                                    return if (kotlin.math.abs(distance) < 1f) 0f else distance
                                }
                            }
                        }
                        CompositionLocalProvider(LocalBringIntoViewSpec provides scroll) { wall(focusFrame) }
                    }
                }

                // Right side panel: fixed 305 dp (610 px on 1080p plan), darkened 24% black, never moves wall.
                Box(
                    Modifier
                        .width(305.dp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val tr = transition ?: return@graphicsLayer
                            val p = tr.progress()
                            if (p < 0.999f) {
                                val z = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
                                alpha = z
                                translationX = (1f - z) * panelSlidePx
                            }
                        }
                        .background(Color.Black.copy(alpha = 0.24f))
                        .testTag("place.sidePanel"),
                ) {
                    SidePanelContent(panel, emptyPanelText, reduceMotion)
                }
            }

            SlidingFocusOverlay(
                // Avoid drawing a tab or poster outline over the moving place title.
                modifier = Modifier.graphicsLayer {
                    val p = transition?.progress?.invoke() ?: 1f
                    alpha = ((p - 0.6f) / 0.4f).coerceIn(0f, 1f)
                },
                state = focusFrame,
                defaultColor = brand.focus,
                active = !covered,
            )
        }
    }
}

@Composable
private fun SidePanelContent(panel: SidePanelInfo?, emptyText: String?, reduceMotion: Boolean) {
    val brand = LocalBrand.current
    val ms = if (reduceMotion) 0 else (TileMotion.PANEL_RESPONSE * 1000).toInt()
    AnimatedContent(
        targetState = panel,
        transitionSpec = { fadeIn(tween(ms)) togetherWith fadeOut(tween(ms / 2)) },
        contentKey = { it?.key ?: "" },
        label = "sidePanel",
    ) { info ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = 22.dp, end = 22.dp, top = 74.dp, bottom = 24.dp),
        ) {
            if (info == null) {
                if (!emptyText.isNullOrBlank()) {
                    Text(
                        emptyText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = brand.text.copy(alpha = 0.85f),
                    )
                }
                return@Column
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(DesignTokens.pictureRadiusTv))
                    .background(Color.Black.copy(alpha = 0.28f)),
            ) {
                RemoteImage(
                    info.wideImage,
                    Modifier.fillMaxSize(),
                    landscapeOnly = info.landscapeOnly,
                    size = ArtSize.Wide,
                )
            }
            Spacer(Modifier.height(16.dp))
            SidePanelTitle(info.title, info.logo)
            if (!info.why.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    info.why,
                    fontFamily = Bricolage,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = brand.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!info.facts.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    info.facts,
                    fontFamily = Bricolage,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = brand.text.copy(alpha = 0.9f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!info.overview.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    info.overview,
                    fontFamily = Bricolage,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    color = brand.text.copy(alpha = 0.92f),
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SidePanelTitle(title: String, logo: String?) {
    val brand = LocalBrand.current
    val logoPath = logo?.takeIf { it.isNotBlank() }
    var failed by remember(logoPath) { mutableStateOf(false) }
    if (logoPath == null || failed) {
        Text(
            title,
            fontFamily = BricolageDisplay,
            fontWeight = FontWeight.Bold,
            fontSize = 27.sp,
            lineHeight = 29.sp,
            letterSpacing = (-0.015).em,
            color = brand.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    val s = LocalServices.current
    val context = LocalContext.current
    AsyncImage(
        model = remember(logoPath) {
            ImageRequest.Builder(context).data(s.client.url(logoPath))
                .size(ArtSize.TitleLogo.width, ArtSize.TitleLogo.height).precision(Precision.INEXACT).build()
        },
        imageLoader = s.images,
        contentDescription = title,
        contentScale = ContentScale.Fit,
        alignment = Alignment.CenterStart,
        onError = { failed = true },
        modifier = Modifier.widthIn(max = 240.dp).fillMaxWidth().height(54.dp),
    )
}

/** One underlined word tab (no pill box), 44 dp touch target on phone and sliding focus frame on TV. */
@Composable
fun PlaceWordTab(
    label: String,
    selected: Boolean,
    phone: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    Column(
        modifier
            .width(IntrinsicSize.Max)
            .then(if (phone) Modifier.heightIn(min = 44.dp) else Modifier)
            .tileClickable(phone = phone, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = if (phone) 6.dp else 4.dp)
            .semantics {
                role = Role.Tab
                this.selected = selected
                contentDescription = label
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            fontFamily = Bricolage,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = if (phone) 16.sp else 15.sp,
            color = if (selected) brand.text else brand.placeSecondary,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) brand.text else Color.Transparent),
        )
    }
}

/** Horizontal scrolling word tabs for phone place pages, with an optional trailing Filter button. */
@Composable
fun PhoneUnderlineTabs(
    tabs: List<PlaceTab>,
    selectedTab: String,
    onSelectTab: (String) -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    spacing: Dp = 16.dp,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(
            modifier = Modifier.weight(1f).testTag("place.tabs"),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            contentPadding = PaddingValues(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(tabs, key = { it.key }) { tab ->
                PlaceWordTab(
                    label = tab.label,
                    selected = tab.key == selectedTab,
                    phone = true,
                    onClick = { onSelectTab(tab.key) },
                    modifier = Modifier.testTag("place.tab.${tab.key}"),
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            trailing()
        }
    }
}

/** Quiet flat button for "Filter" at the end of the Movies/Shows tab line. */
@Composable
fun PlaceActionWord(
    label: String,
    active: Boolean,
    phone: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    Box(
        modifier
            .then(if (phone) Modifier.heightIn(min = 44.dp) else Modifier)
            .clip(RoundedCornerShape(if (phone) 12.dp else 8.dp))
            .background(if (active) brand.action else Color.Black.copy(alpha = 0.24f))
            .tileClickable(phone = phone, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (phone) 12.dp else 12.dp, vertical = if (phone) 6.dp else 6.dp)
            .semantics {
                role = Role.Button
                contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontFamily = Bricolage,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (phone) 14.sp else 14.sp,
            color = if (active) brand.actionText else brand.text,
            maxLines = 1,
        )
    }
}

internal fun cardParts(vararg parts: String?): List<String> =
    parts.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }

internal fun cardDescription(vararg parts: String?): String =
    cardParts(*parts).distinct().joinToString(", ").ifEmpty { "Untitled" }

/** Put the episode number first so it is visible on narrow posters. */
internal fun LibraryItem.cardTitle(seasonNumber: Int? = season?.toInt()): String {
    if (kind != "episode") return title
    val episode = listOfNotNull(seasonNumber?.let { "S$it" }, number?.let { "E${it.toInt()}" }).joinToString(" ")
    return cardParts(episode, title).joinToString(" · ")
}

/** Keep the focus frame on the picture, but scroll the entire labeled card into view. */
@Composable
internal fun Modifier.revealCardOnFocus(enabled: Boolean): Modifier {
    if (!enabled) return this
    val requester = remember { BringIntoViewRequester() }
    val overscan = with(LocalDensity.current) { 28.dp.toPx() }
    var area by remember { mutableStateOf(Rect.Zero) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, area) {
        if (focused && !area.isEmpty) requester.bringIntoView(area)
    }
    return bringIntoViewRequester(requester)
        .onSizeChanged { area = Rect(0f, -overscan, it.width.toFloat(), it.height + overscan) }
        .onFocusChanged { focused = it.hasFocus }
}

/** TV walls with a side panel identify the focused title there. The transition always uses the art alone. */
@Composable
fun WallPosterCard(
    item: LibraryItem,
    phone: Boolean,
    focusKey: Any,
    focusFrame: FocusFrameState? = LocalFocusFrame.current,
    caption: String? = null,
    showTitle: Boolean = phone,
    onFocus: () -> Unit = {},
    onClick: (Rect?) -> Unit,
    onLongClick: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    val radius = if (phone) DesignTokens.pictureRadiusPhone else DesignTokens.pictureRadiusTv
    var bounds by remember { mutableStateOf<Rect?>(null) }

    val title = if (showTitle) item.cardTitle() else item.title
    val highlight = rememberCardHighlight()
    val action = Modifier.cardClickable(phone, onClick = { onClick(bounds) }, onLongClick = onLongClick)
        .semantics(mergeDescendants = true) {
            role = Role.Button
            contentDescription = cardDescription(title, caption)
        }
    Column(modifier.fillMaxWidth().trackCard(highlight)
        .then(if (phone) action else Modifier).revealCardOnFocus(!phone && showTitle)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .onGloballyPositioned { c -> if (c.isAttached) bounds = c.boundsInRoot() }
                .then(if (!phone && focusFrame != null) Modifier.focusFrameTarget(focusKey, radius, focusFrame) else Modifier)
                .onFocusChanged { if (it.isFocused) onFocus() }
                .clip(RoundedCornerShape(radius))
                .background(Color.Black.copy(alpha = 0.28f))
                .then(if (phone) Modifier else action),
        ) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleSmall,
                color = brand.text.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.Center).padding(10.dp)
                    .clearAndSetSemantics { },
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            RemoteImage(item.image, Modifier.fillMaxSize(), size = ArtSize.Poster)
            if (item.streams == true) {
                LiveBadge("Stream", Modifier.align(Alignment.TopStart).padding(6.dp), live = false)
            }
            if (phone && onDismiss != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(44.dp)
                        .tap(onDismiss)
                        .semantics {
                            role = Role.Button
                            contentDescription = "Dismiss ${item.title}"
                            onClick { onDismiss(); true }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(26.dp).clip(CircleShape).background(brand.background.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = null, tint = brand.text, modifier = Modifier.size(16.dp))
                    }
                }
            }
            scheduledBy(item.owner, item.mine)?.let {
                Text(
                    it,
                    color = brand.text,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(brand.background.copy(alpha = 0.8f)).padding(6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            item.watched?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
        }
        val hasTitle = showTitle && title.isNotBlank()
        if (hasTitle) {
            Spacer(Modifier.height(if (phone) 6.dp else 10.dp))
            CardTitle(title, brand.text, highlight)
        }
        if (!caption.isNullOrBlank() && (!hasTitle || caption != title)) {
            Spacer(Modifier.height(if (hasTitle) 2.dp else 6.dp))
            Text(
                caption,
                modifier = Modifier.semantics { hideFromAccessibility() },
                fontFamily = Bricolage,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (phone) 13.sp else 13.sp,
                color = brand.text.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Flat 16:9 wide card for Continue watching, Saved channels, Saved recordings, and TV Episodes.
 * No shadow, no per-card border on TV (uses [SlidingFocusOverlay]).
 */
@Composable
fun WallWideCard(
    title: String,
    subtitle: String?,
    image: String?,
    phone: Boolean,
    focusKey: Any,
    focusFrame: FocusFrameState? = LocalFocusFrame.current,
    progress: Float? = null,
    logo: String? = null,
    badge: String? = null,
    badgeLive: Boolean = false,
    landscapeOnly: Boolean = false,
    attribution: String? = null,
    onFocus: () -> Unit = {},
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    val radius = if (phone) DesignTokens.pictureRadiusPhone else DesignTokens.pictureRadiusTv

    val highlight = rememberCardHighlight()
    val action = Modifier.cardClickable(phone, onClick = onClick, onLongClick = onLongClick)
        .semantics(mergeDescendants = true) {
            role = Role.Button
            contentDescription = cardDescription(title, subtitle, attribution)
        }
    Column(modifier.fillMaxWidth().trackCard(highlight)
        .then(if (phone) action else Modifier).revealCardOnFocus(!phone)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .then(if (!phone && focusFrame != null) Modifier.focusFrameTarget(focusKey, radius, focusFrame) else Modifier)
                .onFocusChanged { if (it.isFocused) onFocus() }
                .clip(RoundedCornerShape(radius))
                .background(Color.Black.copy(alpha = 0.30f))
                .then(if (phone) Modifier else action),
        ) {
            RemoteImage(image, Modifier.fillMaxSize(), landscapeOnly = landscapeOnly, size = ArtSize.Wide)
            if (!logo.isNullOrBlank()) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .size(width = 48.dp, height = 30.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(brand.background.copy(alpha = 0.85f)),
                ) {
                    RemoteImage(logo, Modifier.fillMaxSize().padding(4.dp), ContentScale.Fit, size = ArtSize.Logo)
                }
            }
            if (!badge.isNullOrBlank()) {
                LiveBadge(badge, Modifier.align(Alignment.TopStart).padding(8.dp), live = badgeLive)
            }
            if (progress != null && progress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 7.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(brand.text.copy(alpha = 0.33f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .background(brand.progress),
                    )
                }
            }
        }
        val lines = cardParts(subtitle, attribution)
        if (title.isNotBlank() || lines.isNotEmpty()) Spacer(Modifier.height(if (phone) 7.dp else 10.dp))
        if (title.isNotBlank()) CardTitle(title, brand.text, highlight)
        for (line in lines) {
            Spacer(Modifier.height(2.dp))
            Text(
                line,
                modifier = Modifier.semantics { hideFromAccessibility() },
                fontFamily = Bricolage,
                fontWeight = FontWeight.Medium,
                fontSize = if (phone) 14.sp else 13.sp,
                color = brand.placeSecondary,
                maxLines = if (phone) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
