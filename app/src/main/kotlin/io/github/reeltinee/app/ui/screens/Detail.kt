package io.github.reeltinee.app.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import io.github.reeltinee.app.api.CastPerson
import io.github.reeltinee.app.api.ItemDetail
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.scheduledBy
import io.github.reeltinee.app.api.shownPeople
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.Bricolage
import io.github.reeltinee.app.ui.BricolageDisplay
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.DesignTokens
import io.github.reeltinee.app.ui.FocusFrameState
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalFocusFrame
import io.github.reeltinee.app.ui.LocalKids
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalPermissions
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.PlaceWordTab
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.ProgressLine
import io.github.reeltinee.app.ui.RemoteImage
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.SlidingFocusOverlay
import io.github.reeltinee.app.ui.TileMotion
import io.github.reeltinee.app.ui.backProgress
import io.github.reeltinee.app.ui.TitleFacts
import io.github.reeltinee.app.ui.WallPosterCard
import io.github.reeltinee.app.ui.WallWideCard
import io.github.reeltinee.app.ui.cardTitle
import io.github.reeltinee.app.ui.touchCardCount
import io.github.reeltinee.app.ui.adjustForContrast
import io.github.reeltinee.app.ui.focusFrameTarget
import io.github.reeltinee.app.ui.isReduceMotion
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.ui.prefetchArt
import io.github.reeltinee.app.ui.tileClickable
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.reeltinee.app.api.Ratings
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Extracts a title page's background tint from its artwork and guarantees at least 7:1 contrast
 * against cream text (WCAG AAA). Pure pixel logic is separated for unit testing.
 */
internal object TitleTint {
    fun extractFromPixels(
        pixels: IntArray,
        fallback: Color,
        foreground: Color,
        minRatio: Double = 7.0,
    ): Color {
        var rSum = 0.0
        var gSum = 0.0
        var bSum = 0.0
        var wSum = 0.0
        for (argb in pixels) {
            val a = (argb ushr 24) and 0xFF
            if (a < 180) continue
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            val mx = maxOf(r, g, b)
            val mn = minOf(r, g, b)
            val lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
            if (lum < 0.06 || lum > 0.94) continue
            val sat = if (mx == 0) 0.0 else (mx - mn).toDouble() / mx.toDouble()
            // Favor chromatic mid-tones while still accepting muted/monochrome artwork.
            val weight = 0.15 + sat * sat * 3.0
            rSum += r * weight
            gSum += g * weight
            bSum += b * weight
            wSum += weight
        }
        val base = if (wSum <= 0.0) {
            fallback
        } else {
            // Pull slightly dark so even bright posters become a rich deep ground before contrast clamp.
            val r = ((rSum / wSum) * 0.65).toInt().coerceIn(0, 255)
            val g = ((gSum / wSum) * 0.65).toInt().coerceIn(0, 255)
            val b = ((bSum / wSum) * 0.65).toInt().coerceIn(0, 255)
            Color(r, g, b)
        }
        return adjustForContrast(base, foreground, minRatio)
    }

    fun extractFromBitmap(
        bitmap: Bitmap?,
        fallback: Color,
        foreground: Color,
        minRatio: Double = 7.0,
    ): Color {
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) {
            return adjustForContrast(fallback, foreground, minRatio)
        }
        val pixels = runCatching {
            val cols = 12
            val rows = 12
            val out = IntArray(cols * rows)
            var idx = 0
            for (y in 0 until rows) {
                val py = ((y + 0.5f) / rows * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
                for (x in 0 until cols) {
                    val px = ((x + 0.5f) / cols * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                    out[idx++] = bitmap.getPixel(px, py)
                }
            }
            out
        }.getOrNull() ?: return adjustForContrast(fallback, foreground, minRatio)
        return extractFromPixels(pixels, fallback, foreground, minRatio)
    }
}

/**
 * Color Tiles title page:
 * - Ground color is extracted from the title's own poster, darkened to >= 7:1 contrast with cream.
 * - TV: full-height 2:3 poster on the left, Display title (or logo art), facts, overview, Play +
 *   Save + More buttons, and Episodes or More like this + Cast on the right, with a single sliding
 *   focus line.
 * - Phone: bottom sheet rising over the darkened source page with the poster overhanging its top
 *   edge, expandable by vertical drag and dismissible via drag-down or predictive back.
 */
@Composable
fun DetailScreen(
    ref: String,
    originRect: Rect? = null,
    bottomDockPadding: Dp = 0.dp,
) {
    val kids = LocalKids.current
    val permissions = LocalPermissions.current
    val known = permissions != null || LocalHomeStore.current.me != null
    val mayReport = known && !kids && permissions?.reportProblems != false
    val mayKeep = known && !kids && permissions?.keep != false
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val services = LocalServices.current
    val client = services.client
    val context = LocalContext.current
    val phone = LocalPhone.current
    val reduceMotion = remember(context) { isReduceMotion(context) }

    var detail by remember(ref) { mutableStateOf<ItemDetail?>(null) }
    var error by remember(ref) { mutableStateOf<String?>(null) }
    var similar by remember(ref) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var seasons by remember(ref) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var selectedRef by rememberSaveable(ref) { mutableStateOf<String?>(null) }
    val season = seasons.firstOrNull { it.ref == selectedRef }
    var seasonsFailed by remember(ref) { mutableStateOf(false) }
    var episodesFailed by remember(ref) { mutableStateOf(false) }
    var seasonRetry by remember(ref) { mutableStateOf(0) }
    var episodeRetry by remember(ref) { mutableStateOf(0) }
    var episodes by remember(ref) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var episodeListLoaded by remember(ref) { mutableStateOf(false) }
    val states = remember(ref) { mutableStateMapOf<String, ItemDetail>() }
    val gate = remember(ref) { Semaphore(4) }
    var next by remember(ref) { mutableStateOf<LibraryItem?>(null) }
    var reporting by remember(ref) { mutableStateOf(false) }
    var moreOpen by remember(ref) { mutableStateOf(false) }

    val fallbackBg = remember(brand) { adjustForContrast(brand.surface, brand.text, 7.0) }
    var extractedBg by remember(ref) { mutableStateOf<Color?>(null) }
    val targetBg = extractedBg ?: fallbackBg
    val groundColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = tween(if (reduceMotion) 0 else 240),
        label = "titleGround",
    )

    LaunchedEffect(ref) {
        nav.load { client.item(ref) }.onSuccess { detail = it }.onFailure { error = it.message ?: "Couldn't load this title." }
        if (detail == null) return@LaunchedEffect
        nav.load { client.similar(ref) }.onSuccess {
            similar = it
            prefetchArt(context, services, it.take(12).map { s -> s.image }, ArtSize.Poster)
        }
    }
    LaunchedEffect(ref, detail?.kind, seasonRetry) {
        if (detail?.kind != "series") return@LaunchedEffect
        seasonsFailed = false
        val upcoming = async { nav.load { client.nextEpisode(ref) }.getOrNull()?.item }
        val result = nav.load { client.seasons(ref) }
        next = upcoming.await()
        result.onSuccess {
            seasons = it.distinctBy { s -> s.ref }
            selectedRef = TitlePage.seasonFor(seasons, selectedRef, next)?.ref
            if (seasons.isEmpty()) episodeListLoaded = true
        }.onFailure { seasonsFailed = true }
    }
    LaunchedEffect(season?.ref, episodeRetry) {
        episodes = emptyList()
        episodesFailed = false
        episodeListLoaded = false
        val s = season ?: return@LaunchedEffect
        nav.load { client.episodes(ref, s.ref) }.onSuccess {
            episodes = it.distinctBy { e -> e.ref }
            prefetchArt(context, services, it.take(12).map { e -> e.image }, ArtSize.Wide)
        }.onFailure { episodesFailed = true }
        episodeListLoaded = true
    }
    val episodeError: (@Composable () -> Unit)? = if (seasonsFailed || episodesFailed) {
        {
            Column(Modifier.padding(vertical = 12.dp, horizontal = if (phone) 0.dp else 40.dp)) {
                Text(if (seasonsFailed) "Couldn't load seasons." else "Couldn't load episodes.", color = brand.text)
                ChoiceButton("Try again") { if (seasonsFailed) seasonRetry++ else episodeRetry++ }
            }
        }
    } else null

    val upState = remember(ref, season) {
        derivedStateOf { if (detail?.kind == "series") TitlePage.upNext(next, episodes, states, season?.number?.toInt()) else null }
    }
    val up by upState
    val upTotal by remember(upState) { derivedStateOf { upState.value?.let { TitlePage.totalMs(it.episode, states[it.episode.ref]) } } }
    up?.episode?.ref?.let { EpisodeDetails(it, states, gate) }

    val d = detail
    if (d == null) {
        Box(Modifier.fillMaxSize().background(if (phone) Color.Black.copy(alpha = 0.45f) else groundColor)) {
            Centered(error ?: "Loading…")
        }
        return
    }

    val saveScope = LocalLifecycleOwner.current.lifecycleScope
    val favorite = remember(d.ref) { InstantToggle(d.favorite == true, TitlePage.FAVORITE_FAILED) { client.setFavorite(d.ref, it) } }
    val watched = remember(d.ref) { InstantToggle(d.played == true, TitlePage.WATCHED_FAILED) { client.setPlayed(d.ref, it) } }
    val playedNow = if (d.kind == "movie") watched.shown else d.played == true
    val coming = TitlePage.coming(d, LocalDate.now())
    val resume = if (playedNow || coming != null) 0L else (d.resumeSeconds ?: 0) * 1000
    val seasonNumber = season?.number?.toInt()
    val playEpisode = { e: LibraryItem, at: Long ->
        nav.open(Route.Player(Play.Title(e.ref, e.title, d.title, at, e.image, episode = true)))
    }

    // Warm up what Play would start while the viewer reads the title page.
    if (coming == null) TitlePage.warmTarget(d.kind, d.ref, resume, up)?.let { (r, at) ->
        io.github.reeltinee.app.ui.WarmPlay(r, at, io.github.reeltinee.app.playback.PlayWarmup.DETAIL_DWELL_MS)
    }

    val primaryLabel = when {
        coming != null -> null
        d.kind == "series" -> {
            val u = up
            TitlePage.primaryLabel(u?.resumeMs ?: 0, u?.let { TitlePage.code(it.season, it.episode.number?.toInt()) }.orEmpty(), u?.again == true)
        }
        resume > 0 -> {
            val code = if (d.kind == "episode") TitlePage.code(d.season?.toInt(), d.number?.toInt()) else ""
            TitlePage.primaryLabel(resume, code)
        }
        else -> "Play"
    }
    val primaryEnabled = coming == null && (d.kind != "series" || up != null)
    val onPrimary = {
        when {
            !primaryEnabled -> Unit
            d.kind == "series" -> up?.let { playEpisode(it.episode, it.resumeMs) }
            else -> nav.open(Route.Player(Play.Title(d.ref, d.title, null, resume, d.image, episode = d.kind == "episode")))
        }
        Unit
    }
    val resumedEpisode = up?.takeIf { it.resumeMs > 0 }?.episode
    val canStartOver = resumedEpisode != null || ((d.kind == "movie" || d.kind == "episode") && resume > 0)
    val canMark = d.kind == "movie" && coming == null
    val localTrailer = d.localTrailers?.firstOrNull { it.ref.isNotBlank() }?.takeUnless { kids }
    val youtube = remember(d.trailer, kids) { if (kids) null else trailerUrl(d.trailer) }
    val canKeep = d.keep && mayKeep
    val hasMoreMenu = canStartOver || canMark || (d.reportIssue && mayReport) || canKeep ||
        localTrailer != null || youtube != null
    var keeping by remember(ref) { mutableStateOf(false) }
    var trailerFailed by remember(ref) { mutableStateOf(false) }
    if (keeping && canKeep) KeepDialog(d.ref) { keeping = false }
    if (trailerFailed) {
        ChoiceDialog("Couldn't open the trailer", onDismiss = { trailerFailed = false }) {
            ChoiceButton("Close") { trailerFailed = false }
        }
    }

    if (moreOpen) {
        val firstChoice = remember { FocusRequester() }
        ChoiceDialog(d.title, onDismiss = { moreOpen = false }) {
            var usedFirst = false
            fun req(): FocusRequester? = if (!usedFirst) { usedFirst = true; firstChoice } else null
            if (canStartOver) {
                ChoiceButton("Play from the start", req()) {
                    moreOpen = false
                    if (resumedEpisode != null) playEpisode(resumedEpisode, 0L)
                    else nav.open(Route.Player(Play.Title(d.ref, d.title, null, 0, d.image, episode = d.kind == "episode")))
                }
            }
            if (canMark) {
                val played = watched.shown
                ChoiceButton(if (played) "Mark unwatched" else "Mark watched", req()) {
                    moreOpen = false
                    watched.toggle(saveScope) { nav.onError(it) }
                }
            }
            if (localTrailer != null || youtube != null) {
                ChoiceButton("Trailer", req()) {
                    moreOpen = false
                    if (localTrailer != null) {
                        client.selectTrailer(localTrailer)
                        val title = localTrailer.title?.takeIf { it.isNotBlank() } ?: "Trailer"
                        nav.open(Route.Player(Play.Title(localTrailer.ref, title, d.title, 0L)))
                    } else if (youtube != null) {
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(youtube))
                        try {
                            context.startActivity(intent)
                        } catch (_: android.content.ActivityNotFoundException) {
                            trailerFailed = true
                        } catch (_: SecurityException) {
                            trailerFailed = true
                        }
                    }
                }
            }
            if (canKeep) {
                ChoiceButton("Keep in the library", req()) { moreOpen = false; keeping = true }
            }
            if (d.reportIssue && mayReport) {
                ChoiceButton("Report a problem", req()) {
                    moreOpen = false
                    reporting = true
                }
            }
            ChoiceButton("Close", req()) { moreOpen = false }
        }
    }
    if (reporting && d.reportIssue && mayReport) ReportProblem(d.ref) { reporting = false }

    if (phone) {
        PhoneTitleSheet(
            d = d,
            groundColor = groundColor,
            bottomDockPadding = bottomDockPadding,
            reduceMotion = reduceMotion,
            coming = coming,
            primaryLabel = primaryLabel,
            primaryEnabled = primaryEnabled,
            onPrimary = onPrimary,
            saved = favorite.shown,
            onToggleSave = { favorite.toggle(saveScope) { nav.onError(it) } },
            hasMoreMenu = hasMoreMenu,
            onMore = { moreOpen = true },
            toggleError = favorite.error ?: watched.error,
            resumeMs = if (d.kind == "series") up?.resumeMs ?: 0 else resume,
            totalMs = if (d.kind == "series") upTotal else d.runtimeSeconds?.times(1000),
            seasons = seasons,
            selectedSeason = season,
            episodes = episodes,
            states = states,
            gate = gate,
            similar = similar,
            episodeError = episodeError,
            onSelectSeason = { selectedRef = it.ref },
            onPlayEpisode = { e -> playEpisode(e, TitlePage.resumeMs(e, states[e.ref])) },
            onOpenSimilar = { item, rect -> nav.open(Route.Detail(item.ref, rect)) },
            onPosterBitmap = { bmp -> extractedBg = TitleTint.extractFromBitmap(bmp, fallbackBg, brand.text, 7.0) },
            onClose = { nav.back() },
        )
    } else {
        TvTitleScreen(
            d = d,
            groundColor = groundColor,
            originRect = originRect,
            reduceMotion = reduceMotion,
            coming = coming,
            primaryLabel = primaryLabel,
            primaryEnabled = primaryEnabled,
            onPrimary = onPrimary,
            saved = favorite.shown,
            onToggleSave = { favorite.toggle(saveScope) { nav.onError(it) } },
            hasMoreMenu = hasMoreMenu,
            onMore = { moreOpen = true },
            toggleError = favorite.error ?: watched.error,
            resumeMs = if (d.kind == "series") up?.resumeMs ?: 0 else resume,
            totalMs = if (d.kind == "series") upTotal else d.runtimeSeconds?.times(1000),
            seasons = seasons,
            selectedSeason = season,
            seasonNumber = seasonNumber,
            episodeListLoaded = episodeListLoaded,
            episodes = episodes,
            states = states,
            gate = gate,
            similar = similar,
            dialogOpen = moreOpen || reporting || keeping || trailerFailed,
            episodeError = episodeError,
            onSelectSeason = { selectedRef = it.ref },
            onPlayEpisode = { e -> playEpisode(e, TitlePage.resumeMs(e, states[e.ref])) },
            onOpenSimilar = { item, rect -> nav.open(Route.Detail(item.ref, rect)) },
            onPosterBitmap = { bmp -> extractedBg = TitleTint.extractFromBitmap(bmp, fallbackBg, brand.text, 7.0) },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvTitleScreen(
    d: ItemDetail,
    groundColor: Color,
    originRect: Rect?,
    reduceMotion: Boolean,
    coming: String?,
    primaryLabel: String?,
    primaryEnabled: Boolean,
    onPrimary: () -> Unit,
    saved: Boolean,
    onToggleSave: () -> Unit,
    hasMoreMenu: Boolean,
    onMore: () -> Unit,
    toggleError: String?,
    resumeMs: Long,
    totalMs: Long?,
    seasons: List<LibraryItem>,
    selectedSeason: LibraryItem?,
    seasonNumber: Int?,
    episodeListLoaded: Boolean,
    episodes: List<LibraryItem>,
    states: MutableMap<String, ItemDetail>,
    gate: Semaphore,
    similar: List<LibraryItem>,
    dialogOpen: Boolean,
    episodeError: (@Composable () -> Unit)?,
    onSelectSeason: (LibraryItem) -> Unit,
    onPlayEpisode: (LibraryItem) -> Unit,
    onOpenSimilar: (LibraryItem, Rect?) -> Unit,
    onPosterBitmap: (Bitmap?) -> Unit,
) {
    val brand = LocalBrand.current
    val focusFrame = remember { FocusFrameState() }
    val primaryFocus = remember(d.ref) { FocusRequester() }
    val listState = rememberLazyListState()
    val episodeRow = rememberLazyListState()
    var returningTo by rememberSaveable(d.ref) { mutableStateOf<String?>(null) }
    val episodeFocus = remember { FocusRequester() }
    val restoreEpisode = remember { returningTo }
    var actionsFocused by remember(d.ref) { mutableStateOf(false) }
    val density = LocalDensity.current
    val keepVisibleSpec = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val end = offset + size
                return when {
                    offset >= 0f && end <= containerSize -> 0f
                    offset < 0f -> offset
                    else -> end - containerSize
                }
            }
        }
    }
    LaunchedEffect(actionsFocused) {
        if (actionsFocused && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) {
            if (reduceMotion) listState.scrollToItem(0, 0) else listState.animateScrollToItem(0, 0)
        }
    }

    // 0.45 s critically damped spring entry: poster moves from source card to full height left;
    // right-side content glides in cleanly after 40%.
    val entry = remember(d.ref) { Animatable(if (reduceMotion || originRect == null) 1f else 0f) }
    val fade = remember(d.ref) { Animatable(if (reduceMotion) 0f else 1f) }
    LaunchedEffect(d.ref, reduceMotion) {
        if (reduceMotion) {
            entry.snapTo(1f)
            fade.animateTo(1f, tween(TileMotion.REDUCE_MOTION_FADE_MS))
        } else {
            fade.snapTo(1f)
            if (originRect != null) entry.animateTo(1f, TileMotion.springSpec(TileMotion.OPEN_RESPONSE))
        }
    }
    LaunchedEffect(d.ref) {
        if (restoreEpisode != null) return@LaunchedEffect
        repeat(6) {
            withFrameNanos { }
            if (runCatching { primaryFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }

    val director = remember(d) { d.shownPeople.firstOrNull { it.isDirector }?.name }
    LaunchedEffect(episodes, episodeListLoaded, episodeError != null) {
        val ref = returningTo ?: return@LaunchedEffect
        if (!episodeListLoaded && episodeError == null) return@LaunchedEffect
        val index = episodes.indexOfFirst { it.ref == ref }
        if (index >= 0) {
            listState.requestScrollToItem(2)
            episodeRow.requestScrollToItem(index)
        } else {
            listState.scrollToItem(0)
        }
        val target = if (index >= 0) episodeFocus else primaryFocus
        repeat(6) {
            withFrameNanos { }
            if (runCatching { target.requestFocus() }.getOrDefault(false)) {
                returningTo = null
                return@LaunchedEffect
            }
        }
    }
    val facts = remember(d, director) {
        TitleFacts.of(
            year = d.year,
            runtimeSeconds = if (d.kind == "series") null else d.runtimeSeconds,
            genres = d.genres,
            director = director,
        ).let { listOfNotNull(it, TitlePage.ratings(d.ratings)).joinToString(" · ").ifEmpty { null } }
    }

    CompositionLocalProvider(LocalFocusFrame provides focusFrame) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = fade.value }
                .background(groundColor)
                .onGloballyPositioned { focusFrame.setHost(it) }
                .testTag("title.screen"),
        ) {
            val posterWidthDp = maxHeight * (2f / 3f)
            val posterWidthPx = with(density) { posterWidthDp.toPx() }
            val rightSlidePx = with(density) { 36.dp.toPx() }

            Row(Modifier.fillMaxSize()) {
                // Full-height poster on the left (edge-to-edge top, left, bottom).
                Box(
                    Modifier
                        .width(posterWidthDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val r = originRect
                            val p = entry.value
                            if (r != null && p < 0.999f && posterWidthPx > 1f) {
                                val s0 = (r.width / posterWidthPx).coerceIn(0.15f, 1f)
                                val sc = s0 + (1f - s0) * p
                                transformOrigin = TransformOrigin(0f, 0f)
                                scaleX = sc
                                scaleY = sc
                                translationX = r.left * (1f - p)
                                translationY = r.top * (1f - p)
                            }
                        }
                        .testTag("title.poster")
                        .background(Color.Black.copy(alpha = 0.25f)),
                ) {
                    TitlePosterImage(d.image, d.title, onPosterBitmap, Modifier.fillMaxSize())
                }

                // Right column: title, facts, overview, buttons, Episodes / More like this, Cast.
                CompositionLocalProvider(LocalBringIntoViewSpec provides keepVisibleSpec) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                val p = entry.value
                                if (p < 0.999f) {
                                    val z = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
                                    alpha = z
                                    translationX = (1f - z) * rightSlidePx
                                }
                            }
                            .focusRestorer(if (returningTo == null) primaryFocus else FocusRequester.Default),
                        contentPadding = PaddingValues(top = 34.dp, bottom = 44.dp),
                    ) {
                    item(key = "head-info") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 40.dp)) {
                            TitleArt(d, phone = false)
                            if (coming != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(coming, style = MaterialTheme.typography.titleMedium, color = brand.text)
                            }
                            if (!facts.isNullOrBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    facts,
                                    fontFamily = Bricolage,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = brand.text.copy(alpha = 0.88f),
                                )
                            }
                            scheduledBy(d.owner, d.mine)?.let {
                                Spacer(Modifier.height(4.dp))
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.text.copy(alpha = 0.82f))
                            }
                            if (d.streams == true) {
                                Spacer(Modifier.height(4.dp))
                                Text(STREAMS_LINE, style = MaterialTheme.typography.bodyMedium, color = brand.text.copy(alpha = 0.82f))
                            }
                            if (!d.overview.isNullOrBlank()) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    d.overview,
                                    fontFamily = Bricolage,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 15.5.sp,
                                    lineHeight = 22.sp,
                                    color = brand.text.copy(alpha = 0.94f),
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (resumeMs > 0 && totalMs != null && totalMs > resumeMs) {
                                Spacer(Modifier.height(12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.width(200.dp).clip(RoundedCornerShape(999.dp))) {
                                        ProgressLine(resumeMs.toFloat() / totalMs)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        "${Format.remaining(totalMs - resumeMs)} left",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = brand.text.copy(alpha = 0.86f),
                                    )
                                }
                            }
                        }
                    }
                    item(key = "head-actions") {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 40.dp, end = 40.dp, top = 20.dp)
                                .onFocusChanged { actionsFocused = it.hasFocus },
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.focusRestorer(primaryFocus),
                            ) {
                                if (primaryLabel != null) TitleButton(
                                    label = primaryLabel,
                                    icon = Icons.Filled.PlayArrow,
                                    primary = true,
                                    enabled = primaryEnabled,
                                    phone = false,
                                    focusKey = "title.play",
                                    focusFrame = focusFrame,
                                    onClick = onPrimary,
                                    modifier = Modifier.focusRequester(primaryFocus).testTag("title.play"),
                                )
                                TitleButton(
                                    label = if (saved) "Saved" else "Save",
                                    icon = if (saved) Icons.Filled.Check else Icons.Filled.Add,
                                    primary = coming != null,
                                    enabled = true,
                                    phone = false,
                                    focusKey = "title.save",
                                    focusFrame = focusFrame,
                                    onClick = onToggleSave,
                                    modifier = (if (coming != null) Modifier.focusRequester(primaryFocus) else Modifier)
                                        .semantics { stateDescription = if (saved) "Saved" else "Not saved" }
                                        .testTag("title.save"),
                                )
                                if (hasMoreMenu) {
                                    TitleButton(
                                        label = "More",
                                        icon = Icons.Outlined.MoreHoriz,
                                        primary = false,
                                        enabled = true,
                                        phone = false,
                                        focusKey = "title.more",
                                        focusFrame = focusFrame,
                                        onClick = onMore,
                                        modifier = Modifier.testTag("title.more"),
                                    )
                                }
                            }
                            toggleError?.let {
                                Spacer(Modifier.height(8.dp))
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.accentText)
                            }
                        }
                    }

                    // Episodes (for shows): clean underline season tabs + 16:9 wide episode cards.
                    if (episodeError != null) item(key = "episode-error") { episodeError() }
                    if (seasons.isNotEmpty()) {
                        item(key = "episodes") {
                            Spacer(Modifier.height(28.dp))
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                Text(
                                    "Episodes",
                                    fontFamily = Bricolage,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = brand.text,
                                )
                                if (seasons.size > 1) {
                                    LazyRow(
                                        state = rememberLazyListState(seasons.indexOf(selectedSeason).coerceAtLeast(0)),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        items(seasons, key = { it.ref }) { s ->
                                            PlaceWordTab(
                                                label = TitlePage.seasonName(s),
                                                selected = s.ref == selectedSeason?.ref,
                                                phone = false,
                                                onClick = { onSelectSeason(s) },
                                                modifier = Modifier.focusFrameTarget("season.${s.ref}", 6.dp, focusFrame),
                                            )
                                        }
                                    }
                                }
                            }
                            var highlighted by remember(selectedSeason?.ref) { mutableStateOf<String?>(null) }
                            highlighted?.let { states[it]?.overview }?.takeIf { it.isNotBlank() }?.let {
                                Text(it, color = brand.text, style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 40.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.height(10.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 40.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.focusRestorer(),
                                state = episodeRow,
                            ) {
                                items(episodes, key = { it.ref }) { e ->
                                    EpisodeDetails(e.ref, states, gate)
                                    val st = states[e.ref]
                                    Box(Modifier.width(196.dp)) {
                                        WallWideCard(
                                            title = e.cardTitle(e.season?.toInt() ?: seasonNumber),
                                            subtitle = TitlePage.episodeFacts(e, st),
                                            image = e.image,
                                            phone = false,
                                            focusKey = "ep.${e.ref}",
                                            onFocus = { highlighted = e.ref },
                                            focusFrame = focusFrame,
                                            progress = TitlePage.progress(e, st),
                                            modifier = if (e.ref == restoreEpisode) Modifier.focusRequester(episodeFocus) else Modifier,
                                            onClick = { returningTo = e.ref; onPlayEpisode(e) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (similar.isNotEmpty()) {
                        item(key = "similar") {
                            Spacer(Modifier.height(28.dp))
                            TvSimilarRow(similar, focusFrame, onOpenSimilar)
                        }
                    }

                    val people = d.shownPeople
                    if (people.isNotEmpty()) {
                        item(key = "cast") {
                            Spacer(Modifier.height(26.dp))
                            Text(
                                "Cast",
                                fontFamily = Bricolage,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = brand.text,
                                modifier = Modifier.padding(horizontal = 40.dp),
                            )
                            Spacer(Modifier.height(10.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 40.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.focusRestorer(),
                            ) {
                                items(people.distinctBy { it.name + "|" + it.caption }, key = { it.name + "|" + it.caption }) { p ->
                                    CastCircle(p, phone = false, focusFrame = focusFrame)
                                }
                            }
                        }
                    }

                    }
                }
            }

            SlidingFocusOverlay(
                state = focusFrame,
                defaultColor = brand.focus,
                active = !dialogOpen,
            )
        }
    }
}

@Composable
private fun TvSimilarRow(
    similar: List<LibraryItem>,
    focusFrame: FocusFrameState,
    onOpenSimilar: (LibraryItem, Rect?) -> Unit,
) {
    val brand = LocalBrand.current
    val list = remember(similar) { similar.distinctBy { it.ref } }
    Text(
        "More like this",
        fontFamily = Bricolage,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        color = brand.text,
        modifier = Modifier.padding(horizontal = 40.dp),
    )
    Spacer(Modifier.height(10.dp))
    LazyRow(
        contentPadding = PaddingValues(horizontal = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.focusRestorer(),
    ) {
        items(list, key = { it.ref }) { s ->
            Box(Modifier.width(93.dp)) {
                WallPosterCard(
                    item = s,
                    phone = false,
                    focusKey = "sim.${s.ref}",
                    showTitle = true,
                    focusFrame = focusFrame,
                    onClick = { rect -> onOpenSimilar(s, rect) },
                )
            }
        }
    }
}

/**
 * Phone title sheet: rises over the darkened source page with the poster standing 26 dp above the
 * sheet's top-left edge, draggable up to full screen or down to close, plus predictive back.
 */
@Composable
private fun PhoneTitleSheet(
    d: ItemDetail,
    groundColor: Color,
    bottomDockPadding: Dp,
    reduceMotion: Boolean,
    coming: String?,
    primaryLabel: String?,
    primaryEnabled: Boolean,
    onPrimary: () -> Unit,
    saved: Boolean,
    onToggleSave: () -> Unit,
    hasMoreMenu: Boolean,
    onMore: () -> Unit,
    toggleError: String?,
    resumeMs: Long,
    totalMs: Long?,
    seasons: List<LibraryItem>,
    selectedSeason: LibraryItem?,
    episodes: List<LibraryItem>,
    states: MutableMap<String, ItemDetail>,
    gate: Semaphore,
    similar: List<LibraryItem>,
    episodeError: (@Composable () -> Unit)?,
    onSelectSeason: (LibraryItem) -> Unit,
    onPlayEpisode: (LibraryItem) -> Unit,
    onOpenSimilar: (LibraryItem, Rect?) -> Unit,
    onPosterBitmap: (Bitmap?) -> Unit,
    onClose: () -> Unit,
) {
    val brand = LocalBrand.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var returningTo by rememberSaveable(d.ref) { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable(d.ref) { mutableStateOf(false) }
    var dragPx by remember(d.ref) { mutableFloatStateOf(0f) }
    var closing by remember(d.ref) { mutableStateOf(false) }
    val openProgress = remember(d.ref) { Animatable(0f) }

    LaunchedEffect(d.ref, reduceMotion) {
        if (reduceMotion) openProgress.animateTo(1f, tween(TileMotion.REDUCE_MOTION_FADE_MS))
        else openProgress.animateTo(1f, TileMotion.springSpec(TileMotion.OPEN_RESPONSE))
    }

    fun dismiss() {
        if (closing) return
        closing = true
        scope.launch {
            if (reduceMotion) openProgress.animateTo(0f, tween(TileMotion.REDUCE_MOTION_FADE_MS))
            else openProgress.animateTo(0f, TileMotion.springSpec(0.36f))
            onClose()
        }
    }

    PredictiveBackHandler(enabled = !closing) { events ->
        val start = openProgress.value
        try {
            events.collect { ev ->
                if (!reduceMotion) openProgress.snapTo(backProgress(start, ev.progress, 0.5f))
            }
            dismiss()
        } catch (e: CancellationException) {
            if (!reduceMotion) scope.launch { openProgress.animateTo(1f, TileMotion.springSpec(0.3f)) }
            throw e
        }
    }

    val director = remember(d) { d.shownPeople.firstOrNull { it.isDirector }?.name }
    val metaLine1 = remember(d) {
        val len = when {
            d.kind == "series" -> null
            d.runtimeSeconds != null && d.runtimeSeconds > 0 -> Format.minutes(d.runtimeSeconds * 1000)
            else -> null
        }
        listOfNotNull(d.year?.toString(), len, TitlePage.ratings(d.ratings)).joinToString(", ").ifEmpty { null }
    }
    val genresLine = remember(d) { d.genres?.take(2)?.filter { it.isNotBlank() }?.joinToString(", ")?.ifEmpty { null } }

    BoxWithConstraints(Modifier.fillMaxSize().testTag("title.screen")) {
        val fullHeightPx = with(density) { maxHeight.toPx() }
        val topMarginDp = if (expanded) 44.dp else maxHeight * 0.34f
        val sheetHeightDp = (maxHeight - topMarginDp - bottomDockPadding).coerceAtLeast(320.dp)
        val sheetTopOverhang = 26.dp
        val sheetList = rememberLazyListState()

        // Dimmed scrim over the source page; tapping closes the sheet.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = openProgress.value * 0.5f }
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = ::dismiss,
                ),
        )

        // Sheet container positioned above the phone dock; poster stands outside its top edge.
        // Under Reduce Motion the sheet fades in place without traveling or dragging.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomDockPadding)
                .fillMaxWidth()
                .height(sheetHeightDp)
                .graphicsLayer {
                    if (reduceMotion) {
                        alpha = openProgress.value.coerceIn(0f, 1f)
                        translationY = 0f
                    } else {
                        val hiddenOffset = fullHeightPx * 0.75f * (1f - openProgress.value)
                        translationY = (hiddenOffset + dragPx).coerceAtLeast(-with(density) { 120.dp.toPx() })
                    }
                },
        ) {
            // Rounded sheet surface in the artwork-tinted ground.
            Column(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(groundColor)
                    .then(
                        if (reduceMotion) Modifier else Modifier.pointerInput(closing, expanded) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    when {
                                        dragPx > 140f && !sheetList.canScrollBackward -> {
                                            dragPx = 0f
                                            if (expanded) expanded = false else dismiss()
                                        }
                                        dragPx < -90f -> {
                                            dragPx = 0f
                                            expanded = true
                                        }
                                        else -> dragPx = 0f
                                    }
                                },
                                onDragCancel = { dragPx = 0f },
                                onVerticalDrag = { _, delta ->
                                    if (delta < 0 || !sheetList.canScrollBackward) dragPx += delta * 0.75f
                                },
                            )
                        },
                    ),
            ) {
                // Drag handle.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(brand.text.copy(alpha = 0.42f)),
                    )
                }

                val episodeColumns = touchCardCount(2)
                val episodeRows = remember(episodes, episodeColumns) { episodes.chunked(episodeColumns) }
                LaunchedEffect(episodeRows) {
                    val ref = returningTo ?: return@LaunchedEffect
                    if (episodeRows.isEmpty()) return@LaunchedEffect
                    val index = episodeRows.indexOfFirst { row -> row.any { it.ref == ref } }
                    if (index >= 0) sheetList.scrollToItem(index + 2)
                    returningTo = null
                }
                val posterColumns = touchCardCount(3)
                LazyColumn(
                    state = sheetList,
                    modifier = Modifier.fillMaxSize().testTag("title.sheet.list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
                ) {
                    item(key = "sheet-header") {
                        // Header text shifted right to clear the overhanging poster (124 dp + 16 dp gap).
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 140.dp, top = 8.dp)
                                .heightIn(min = 152.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                d.title,
                                fontFamily = BricolageDisplay,
                                fontWeight = FontWeight.Bold,
                                fontSize = 28.sp,
                                lineHeight = 30.sp,
                                letterSpacing = (-0.015).em,
                                color = brand.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!metaLine1.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    metaLine1,
                                    fontFamily = Bricolage,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = brand.text.copy(alpha = 0.88f),
                                )
                            }
                            if (!genresLine.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    genresLine,
                                    fontFamily = Bricolage,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    color = brand.text.copy(alpha = 0.84f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                        if (coming != null) {
                            Text(coming, style = MaterialTheme.typography.titleMedium, color = brand.text)
                            Spacer(Modifier.height(8.dp))
                        }
                        PhoneTitleActions(primaryLabel, primaryEnabled, saved, hasMoreMenu, onPrimary, onToggleSave, onMore)

                        toggleError?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.accentText)
                        }
                        if (resumeMs > 0 && totalMs != null && totalMs > resumeMs) {
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f).clip(RoundedCornerShape(999.dp))) {
                                    ProgressLine(resumeMs.toFloat() / totalMs)
                                }
                                Spacer(Modifier.width(10.dp))
                                Text("${Format.remaining(totalMs - resumeMs)} left", style = MaterialTheme.typography.bodySmall, color = brand.text.copy(alpha = 0.85f))
                            }
                        }
                        scheduledBy(d.owner, d.mine)?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(it, style = MaterialTheme.typography.bodySmall, color = brand.text.copy(alpha = 0.82f))
                        }
                        if (d.streams == true) {
                            Spacer(Modifier.height(6.dp))
                            Text(STREAMS_LINE, style = MaterialTheme.typography.bodySmall, color = brand.text.copy(alpha = 0.82f))
                        }
                        if (!d.overview.isNullOrBlank()) {
                            Spacer(Modifier.height(14.dp))
                            Text(
                                d.overview,
                                fontFamily = Bricolage,
                                fontWeight = FontWeight.Medium,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                color = brand.text.copy(alpha = 0.94f),
                            )
                        }
                        if (!director.isNullOrBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Directed by $director",
                                fontFamily = Bricolage,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = brand.text.copy(alpha = 0.82f),
                            )
                        }
                    }

                    // Episodes (lazy-composed so large seasons only fetch details & images as scrolled).
                    if (episodeError != null) item(key = "episode-error") { episodeError() }
                    if (seasons.isNotEmpty()) {
                        item(key = "sheet-episodes-header") {
                            Spacer(Modifier.height(20.dp))
                            Text(
                                "Episodes",
                                fontFamily = BricolageDisplay,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                letterSpacing = (-0.015).em,
                                color = brand.text,
                            )
                            if (seasons.size > 1) {
                                Spacer(Modifier.height(6.dp))
                                LazyRow(
                                    state = rememberLazyListState(seasons.indexOf(selectedSeason).coerceAtLeast(0)),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    items(seasons, key = { it.ref }) { s ->
                                        PlaceWordTab(
                                            label = TitlePage.seasonName(s),
                                            selected = s.ref == selectedSeason?.ref,
                                            phone = true,
                                            onClick = { onSelectSeason(s) },
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        items(episodeRows, key = { "ep-${it.first().ref}" }) { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { e ->
                                    EpisodeDetails(e.ref, states, gate)
                                    val state = states[e.ref]
                                    Column(Modifier.weight(1f)) {
                                        WallWideCard(
                                            title = e.cardTitle(e.season?.toInt() ?: selectedSeason?.number?.toInt()),
                                            subtitle = TitlePage.episodeFacts(e, state),
                                            image = e.image,
                                            phone = true,
                                            focusKey = e.ref,
                                            progress = TitlePage.progress(e, state),
                                            onClick = { returningTo = e.ref; onPlayEpisode(e) },
                                        )
                                        state?.overview?.takeIf { it.isNotBlank() }?.let {
                                            Text(it, color = brand.text, style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.padding(top = 4.dp))
                                        }
                                    }
                                }
                                repeat(episodeColumns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                    }

                    // More like this (3-across poster grid on phone, matching reference).
                    if (similar.isNotEmpty()) {
                        item(key = "sheet-similar") {
                            Spacer(Modifier.height(20.dp))
                            Text(
                                "More like this",
                                fontFamily = BricolageDisplay,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                letterSpacing = (-0.015).em,
                                color = brand.text,
                            )
                            Spacer(Modifier.height(10.dp))
                            val rows = remember(similar, posterColumns) { similar.distinctBy { it.ref }.take(9).chunked(posterColumns) }
                            rows.forEach { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    row.forEach { s ->
                                        Box(Modifier.weight(1f)) {
                                            WallPosterCard(
                                                item = s,
                                                phone = true,
                                                focusKey = "sim.${s.ref}",
                                                onClick = { rect -> onOpenSimilar(s, rect) },
                                            )
                                        }
                                    }
                                    repeat(posterColumns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                    }

                    val people = d.shownPeople
                    if (people.isNotEmpty()) {
                        item(key = "sheet-cast") {
                            Spacer(Modifier.height(18.dp))
                            Text(
                                "Cast",
                                fontFamily = BricolageDisplay,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                letterSpacing = (-0.015).em,
                                color = brand.text,
                            )
                            Spacer(Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(people.distinctBy { it.name + "|" + it.caption }, key = { it.name + "|" + it.caption }) { p ->
                                    CastCircle(p, phone = true, focusFrame = null)
                                }
                            }
                        }
                    }
                }
            }

            // Overhanging poster standing 26 dp above the sheet's top-left edge.
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = 16.dp, y = -sheetTopOverhang)
                    .graphicsLayer {
                        // Follow the lazy header without clipping the overhang at the top of the sheet.
                        val offset = sheetList.firstVisibleItemScrollOffset.toFloat()
                        translationY = -offset
                        alpha = if (sheetList.firstVisibleItemIndex == 0) (1f - offset / size.height).coerceIn(0f, 1f) else 0f
                    }
                    .size(width = 124.dp, height = 186.dp)
                    .clip(RoundedCornerShape(DesignTokens.pictureRadiusPhone))
                    .background(Color.Black.copy(alpha = 0.35f)),
            ) {
                TitlePosterImage(d.image, d.title, onPosterBitmap, Modifier.fillMaxSize())
            }
        }
    }
}

/** Poster loader that passes a software-backed bitmap back to extract the title's ground tint. */
@Composable
private fun TitlePosterImage(
    path: String?,
    title: String,
    onBitmap: (Bitmap?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    if (path.isNullOrBlank()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = brand.text.copy(alpha = 0.75f), textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
        }
        return
    }
    val s = LocalServices.current
    val context = LocalContext.current
    // Keep the tint source and full-height TV art independent of the thumbnail cache.
    val phone = LocalPhone.current
    AsyncImage(
        model = remember(path, phone) {
            ImageRequest.Builder(context)
                .data(s.client.url(path))
                .memoryCacheKeyExtra("titlePoster", if (phone) "phone" else "tv")
                .size(if (phone) 300 else 720, if (phone) 450 else 1080)
                .precision(Precision.EXACT)
                .allowHardware(false)
                .build()
        },
        imageLoader = s.images,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { st -> onBitmap(runCatching { st.result.image.toBitmap() }.getOrNull()) },
        modifier = modifier,
    )
}

/** Title logo art when present, otherwise Display title at 46 sp (TV) or 28 sp (phone). */
@Composable
private fun TitleArt(d: ItemDetail, phone: Boolean) {
    val brand = LocalBrand.current
    val logo = d.logo?.takeIf { it.isNotBlank() }
    var failed by remember(logo) { mutableStateOf(false) }
    if (logo == null || failed || phone) {
        Text(
            d.title,
            fontFamily = BricolageDisplay,
            fontWeight = FontWeight.Bold,
            fontSize = if (phone) 28.sp else 46.sp,
            lineHeight = if (phone) 30.sp else 48.sp,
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
        model = remember(logo) {
            ImageRequest.Builder(context).data(s.client.url(logo))
                .size(ArtSize.TitleLogo.width, ArtSize.TitleLogo.height).precision(Precision.INEXACT).build()
        },
        imageLoader = s.images,
        contentDescription = d.title,
        contentScale = ContentScale.Fit,
        alignment = Alignment.CenterStart,
        onError = { failed = true },
        modifier = Modifier.testTag("title-logo").widthIn(max = 360.dp).fillMaxWidth().height(58.dp),
    )
}

@Composable
private fun TitleButton(
    label: String,
    icon: ImageVector,
    primary: Boolean,
    enabled: Boolean,
    phone: Boolean,
    focusKey: Any,
    focusFrame: FocusFrameState?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    val radius = if (phone) DesignTokens.buttonRadiusPhone else DesignTokens.buttonRadiusTv
    val bg = when {
        !enabled -> Color.Black.copy(alpha = 0.22f)
        primary -> brand.action
        else -> Color.Black.copy(alpha = 0.28f)
    }
    val fg = when {
        !enabled -> brand.text.copy(alpha = 0.55f)
        primary -> brand.actionText
        else -> brand.text
    }
    val act = { if (enabled) onClick() }
    Row(
        modifier
            .height(if (phone) 48.dp else 44.dp)
            .then(if (!phone && focusFrame != null) Modifier.focusFrameTarget(focusKey, radius, focusFrame) else Modifier)
            .clip(RoundedCornerShape(radius))
            .background(bg)
            .tileClickable(phone = phone, role = Role.Button, onClick = act)
            .padding(horizontal = if (phone) 18.dp else 20.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                if (!enabled) disabled()
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(7.dp))
        Text(
            label,
            fontFamily = Bricolage,
            fontWeight = FontWeight.Bold,
            fontSize = if (phone) 15.sp else 15.sp,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EpisodeDetails(ref: String, states: MutableMap<String, ItemDetail>, gate: Semaphore) {
    val client = LocalServices.current.client
    LaunchedEffect(ref) {
        if (states.containsKey(ref)) return@LaunchedEffect
        gate.withPermit {
            try {
                states[ref] = client.item(ref)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
private fun CastCircle(p: CastPerson, phone: Boolean, focusFrame: FocusFrameState?) {
    val brand = LocalBrand.current
    val described = listOf(p.name, p.caption).filter { it.isNotBlank() }.joinToString(", ")
    Column(Modifier.width(if (phone) 88.dp else 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(if (phone) 68.dp else 72.dp)
                .then(if (!phone && focusFrame != null) Modifier.focusFrameTarget("cast.${p.name}.${p.caption}", 36.dp, focusFrame).focusable() else Modifier)
                .clip(CircleShape)
                .background(TitlePage.initialsColor(p.name))
                .semantics { contentDescription = described },
            contentAlignment = Alignment.Center,
        ) {
            Text(p.initials, style = MaterialTheme.typography.titleMedium, color = brand.text)
            RemoteImage(p.image, Modifier.fillMaxSize(), size = ArtSize.Face)
        }
        Spacer(Modifier.height(6.dp))
        Text(p.name, style = MaterialTheme.typography.labelMedium, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (p.caption.isNotBlank()) {
            Text(p.caption, style = MaterialTheme.typography.bodySmall, color = brand.text.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

/** What a title page works out: the episode up next, the primary button's label, an episode's facts. */
internal object TitlePage {
    fun seasonFor(seasons: List<LibraryItem>, previous: String?, next: LibraryItem?): LibraryItem? =
        seasons.firstOrNull { it.ref == previous }
            ?: seasons.firstOrNull { it.ref == next?.parent }
            ?: seasons.firstOrNull { it.number != null && it.number == next?.season }
            ?: seasons.firstOrNull()

    fun ratings(r: Ratings?): String? = listOfNotNull(
        Format.rating(r?.imdb),
        r?.rtCritic?.let { "RT $it%" },
        r?.rtAudience?.let { "Audience $it%" },
        r?.tmdb?.let { "TMDb %.1f".format(it) },
    ).joinToString(" · ").ifEmpty { null }

    fun coming(d: ItemDetail, today: LocalDate): String? {
        if (d.kind != "movie") return null
        val day = d.released?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        if (day != null) return if (day > today) "Coming ${aired.format(day)}" else null
        return d.year?.takeIf { it > today.year }?.let { "Coming $it" }
    }

    /** The episode the primary button plays, where it was left, and its season; [again] when every episode was watched. */
    data class UpNext(val episode: LibraryItem, val resumeMs: Long, val season: Int?, val again: Boolean = false)

    fun played(e: LibraryItem, state: ItemDetail?): Boolean {
        if (state?.played == true) return true
        val p = e.positionMs ?: return false
        val d = e.durationMs ?: return false
        return d > 0 && p >= d * 0.95
    }

    fun resumeMs(e: LibraryItem, state: ItemDetail?): Long {
        if (played(e, state)) return 0
        return state?.resumeSeconds?.takeIf { it > 0 }?.times(1000) ?: e.positionMs?.coerceAtLeast(0) ?: 0
    }

    fun totalMs(e: LibraryItem, state: ItemDetail?): Long? = state?.runtimeSeconds?.takeIf { it > 0 }?.times(1000) ?: e.durationMs?.takeIf { it > 0 }

    fun progress(e: LibraryItem, state: ItemDetail?): Float? {
        if (played(e, state)) return 1f
        val at = resumeMs(e, state)
        val total = totalMs(e, state) ?: return null
        return if (at > 0) (at.toFloat() / total).coerceIn(0f, 1f) else null
    }

    fun upNext(next: LibraryItem?, episodes: List<LibraryItem>, states: Map<String, ItemDetail>, season: Int?): UpNext? {
        if (next != null) return UpNext(next, next.positionMs?.coerceAtLeast(0) ?: 0, next.season?.toInt() ?: season)
        val first = episodes.firstOrNull() ?: return null
        episodes.firstOrNull { resumeMs(it, states[it.ref]) > 0 }?.let { return UpNext(it, resumeMs(it, states[it.ref]), season) }
        val last = episodes.indexOfLast { played(it, states[it.ref]) }
        return when {
            last < 0 -> UpNext(first, 0, season)
            last + 1 < episodes.size -> UpNext(episodes[last + 1], 0, season)
            else -> UpNext(first, 0, season, again = true)
        }
    }

    fun code(season: Int?, number: Int?): String = listOfNotNull(season?.let { "S$it" }, number?.let { "E$it" }).joinToString(" · ")

    fun plate(season: Int?, number: Int?): String? = number?.let { (season?.let { s -> "S$s" } ?: "") + "E$it" }

    fun primaryLabel(resumeMs: Long, code: String, again: Boolean = false): String = when {
        again -> "Watch again"
        resumeMs > 0 -> "Resume from ${Format.clock(resumeMs)}" + if (code.isEmpty()) "" else " · $code"
        else -> if (code.isNotEmpty()) "Play $code" else "Play"
    }

    private val aired = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

    fun airDate(released: String?): String? {
        if (released == null || released.length < 10) return null
        return runCatching { LocalDate.parse(released.take(10)).format(aired) }.getOrNull()
    }

    fun episodeFacts(e: LibraryItem, state: ItemDetail?): String? =
        listOfNotNull(airDate(state?.released ?: e.released), totalMs(e, state)?.let { Format.minutes(it) }).joinToString(" · ").ifEmpty { null }

    const val FAVORITE_FAILED = "Couldn't change Saved. Try again."
    const val WATCHED_FAILED = "Couldn't change Watched. Try again."

    fun warmTarget(kind: String, ref: String, resumeMs: Long, up: UpNext?): Pair<String, Long>? = when (kind) {
        "series" -> up?.let { it.episode.ref to it.resumeMs }
        "movie", "episode" -> ref to resumeMs
        else -> null
    }

    fun seasonName(s: LibraryItem): String = s.title.ifBlank { s.number?.toInt()?.let { "Season $it" } ?: "Season" }

    private val grounds = listOf(0xFF2E6F8E, 0xFFC0573E, 0xFF6A4C93, 0xFF5B6770, 0xFF35508F, 0xFF8E3B4F, 0xFF3F7D4E, 0xFFB8862B)

    fun initialsColor(name: String): Color = Color(grounds[Math.floorMod(name.hashCode(), grounds.size)])
}

/** What a streamed title's detail says under its facts. */
const val STREAMS_LINE = "Streams, may take a few seconds to start"

/** Let a long resume label take its own line on a narrow phone. */
@Composable
internal fun PhoneTitleActions(
    primaryLabel: String?,
    primaryEnabled: Boolean,
    saved: Boolean,
    hasMoreMenu: Boolean,
    onPrimary: () -> Unit,
    onToggleSave: () -> Unit,
    onMore: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val brand = LocalBrand.current
        val required = if ((primaryLabel?.length ?: 0) > 9) 410.dp else 288.dp
        val stacked = maxWidth < required * scale.coerceAtLeast(1f)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (primaryLabel != null) TitleButton(
                label = primaryLabel,
                icon = Icons.Filled.PlayArrow,
                primary = true,
                enabled = primaryEnabled,
                phone = true,
                focusKey = "title.play",
                focusFrame = null,
                onClick = onPrimary,
                modifier = (if (stacked) Modifier.fillMaxWidth() else Modifier.weight(1f)).testTag("title.play"),
            )
            TitleButton(
                label = if (saved) "Saved" else "Save",
                icon = if (saved) Icons.Filled.Check else Icons.Filled.Add,
                primary = primaryLabel == null,
                enabled = true,
                phone = true,
                focusKey = "title.save",
                focusFrame = null,
                onClick = onToggleSave,
                modifier = Modifier
                    .semantics { stateDescription = if (saved) "Saved" else "Not saved" }
                    .testTag("title.save"),
            )
            if (hasMoreMenu) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(DesignTokens.buttonRadiusPhone))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .tileClickable(phone = true, onClick = onMore)
                        .semantics {
                            role = Role.Button
                            contentDescription = "More options"
                        }
                        .testTag("title.more"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.MoreHoriz, contentDescription = null, tint = brand.text, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}
