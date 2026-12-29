package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Switch
import androidx.tv.material3.SwitchDefaults
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.FollowedTeam
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.SportsChannel
import io.github.reeltinee.app.api.SportsGame
import io.github.reeltinee.app.api.SportsStats
import io.github.reeltinee.app.api.SportsTeam
import io.github.reeltinee.app.api.SportsTeamEntry
import io.github.reeltinee.app.api.SportsView
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LiveBadge
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalCovered
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalReturns
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Nav
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.ui.prefetchSquare
import io.github.reeltinee.app.ui.squareRequest
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import io.github.reeltinee.app.ui.tap
import io.github.reeltinee.app.ui.screens.SportsModel.Filter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * What the sports view holds while it's on screen: the games, the person's followed teams and
 * Hide scores (preferences, the same on every device), the games revealed by a long press (never
 * saved, gone when the screen goes), and the filter.
 */
@Stable
internal class SportsState(private val client: ReeltineeClient, private val nav: Nav, private val scope: CoroutineScope) {
    var view by mutableStateOf<SportsView?>(null)
    var loadFailed by mutableStateOf(false)
    var message by mutableStateOf<String?>("Loading the games…")
    var followed by mutableStateOf<List<FollowedTeam>>(emptyList())
    /** Hide scores: on until the preferences say otherwise, and on when they can't be read (no spoilers). */
    var hide by mutableStateOf(true)
    var revealed by mutableStateOf<Set<String>>(emptySet())
    var filter by mutableStateOf<Filter>(Filter.LiveNow)
    var teamsOpen by mutableStateOf(false)
    var saveError by mutableStateOf<String?>(null)
    /** Bumped by each load, so the stats of the game in view are asked again too. */
    var loads by mutableIntStateOf(0)

    fun shown(g: SportsGame) = SportsModel.scoresShown(g, hide, revealed)

    fun reveal(g: SportsGame) {
        if (hide && SportsModel.hasScore(g)) revealed = SportsModel.reveal(revealed, g.id)
    }

    // Saves one at a time, newest wins: quick changes can't land on the server out of order.
    private val hideSave = LatestSave(true)
    private val teamsSave = LatestSave<List<FollowedTeam>>(emptyList())

    suspend fun loadPrefs() {
        runCatching { client.preferences() }.onSuccess { p ->
            followed = p.sportsTeams.orEmpty()
            hide = p.sportsHideScores
            teamsSave.reset(followed)
            hideSave.reset(hide)
        }.onFailure { if (it is CancellationException) throw it }
    }

    suspend fun load() {
        loadFailed = false
        if (view == null) message = "Loading the games…"
        nav.load { client.sports(finals = true) }
            .onSuccess { v ->
                view = v
                message = if (v == null) "This server has no sports view." else null
                loads++
            }
            .onFailure {
                loadFailed = true
                if (view == null) message = it.message ?: "Couldn't load the games."
            }
    }

    /** Saves Hide scores at once; a failed save of the newest choice puts back what the server has. */
    fun saveHide(on: Boolean) {
        hide = on
        saveError = null
        val n = hideSave.ask()
        scope.launch {
            val back = hideSave.send(n, on, failed = nav.onError) { client.setSportsHideScores(it) } ?: return@launch
            hide = back
            saveError = "Couldn't save Hide scores. Try again."
        }
    }

    /** Follows or unfollows a team at once; a failed save of the newest list puts back what the server has. */
    fun toggle(team: FollowedTeam) {
        val next = SportsModel.toggle(followed, team)
        followed = next
        view = view?.let { SportsModel.withFollowed(it, next) }
        saveError = null
        val n = teamsSave.ask()
        scope.launch {
            val back = teamsSave.send(n, next, failed = nav.onError) { client.setSportsTeams(it) } ?: return@launch
            followed = back
            view = view?.let { SportsModel.withFollowed(it, back) }
            saveError = "Couldn't save your teams. Try again."
        }
    }
}

/**
 * The sports view: the games on the person's own channels, live first, with scores when the
 * server has a scores source. A TV tab of its own; on a phone, a part of Live TV.
 */
@Composable
fun SportsScreen() {
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val scope = rememberCoroutineScope()
    val st = remember(client) { SportsState(client, nav, scope) }
    val covered = LocalCovered.current
    val returns = LocalReturns.current
    var retries by remember(st) { mutableIntStateOf(0) }
    LaunchedEffect(st, returns, retries) { st.loadPrefs() }
    // Every 30 s while games are live, else every 2 minutes; never while the player covers it.
    LaunchedEffect(st, covered, retries) {
        if (covered) return@LaunchedEffect
        while (true) {
            st.load()
            delay(SportsModel.refreshMs(st.view))
        }
    }
    // Every game's logos at the sizes the badges draw them, as the games come: a card draws its
    // logo in its first frame, nothing pops in as the remote moves (the smoothness rules).
    val services = LocalServices.current
    val context = LocalContext.current
    val density = LocalDensity.current.density
    LaunchedEffect(st.view) {
        val v = st.view ?: return@LaunchedEffect
        val px = SportsModel.BADGE_DP.map { (it * density).toInt() }
        prefetchSquare(context, services, SportsModel.logoPaths(v.games + v.finals.orEmpty(), px).map { it to SportsModel.logoSize(it) })
    }
    if (st.teamsOpen) TeamsDialog(st)
    val v = st.view
    if (v == null) {
        if (st.loadFailed) LiveLoadError(st.message.orEmpty()) { retries++ }
        else Centered(st.message ?: "Loading the games…")
        return
    }
    if (LocalPhone.current) PhoneSports(st, v) else TvSports(st, v)
}

@Composable
private fun is24(): Boolean = io.github.reeltinee.app.ui.LocalClock24.current

/** Plays [c]: live with the game's other channels to zap through, or a game that's over from its start (catch-up). */
internal fun play(nav: Nav, c: SportsChannel, game: SportsGame) {
    if (game.state == "post") {
        if (c.catchup == true) nav.open(Route.Player(Play.Catchup(c.channel.asChannel(), c.programme())))
        return
    }
    nav.open(Route.Player(Play.Live(c.channel.asChannel(), game.channels.map { it.channel.asChannel() })))
}

/** The channels a game plays on: all of them, or for a game that's over those whose archive kept it. */
internal fun playable(g: SportsGame): List<SportsChannel> = if (g.state == "post") SportsModel.replayable(g) else g.channels

// TV

@Composable
private fun TvSports(st: SportsState, v: SportsView) {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val live = remember(v, st.filter) { SportsModel.live(v, st.filter) }
    val later = remember(v, st.filter) { SportsModel.later(v, st.filter) }
    val finals = remember(v, st.filter) { SportsModel.finals(v, st.filter) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    val selected = (live + later + finals).firstOrNull { it.id == selectedId } ?: live.firstOrNull() ?: later.firstOrNull() ?: finals.firstOrNull()
    val zone = ZoneId.systemDefault()
    val h24 = is24()
    Column(Modifier.fillMaxSize()) {
        FilterBar(st, Modifier.padding(start = Gutter, end = Gutter, top = 8.dp, bottom = 8.dp))
        Row(Modifier.fillMaxSize().padding(start = Gutter, end = Gutter)) {
            LazyColumn(
                Modifier.weight(0.62f).fillMaxHeight().focusRestorer(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "live-heading") {
                    Text(SportsModel.liveHeading(live.size), style = MaterialTheme.typography.headlineSmall, color = brand.text)
                }
                if (live.isEmpty()) {
                    item(key = "live-none") {
                        Text(
                            if (st.filter == Filter.MyTeams && st.followed.isEmpty()) "Follow a team with All teams… to see its games here."
                            else "No games on your channels right now.",
                            style = MaterialTheme.typography.bodyMedium, color = brand.textMuted,
                        )
                    }
                }
                items(live.distinctBy { it.id }.chunked(2), key = { pair -> "live-" + pair.joinToString("|") { it.id } }) { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        for (g in pair) {
                            TvGameCard(
                                g, v, st, Modifier.weight(1f),
                                onFocus = { selectedId = g.id },
                                onClick = { g.channels.firstOrNull()?.let { play(nav, it, g) } },
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (later.isNotEmpty()) {
                    item(key = "later-heading") {
                        Text("Later today", style = MaterialTheme.typography.headlineSmall, color = brand.text, modifier = Modifier.padding(top = 4.dp))
                    }
                    item(key = "later-row") {
                        LazyRow(
                            Modifier.focusRestorer().focusProperties {
                                onExit = { if (requestedFocusDirection == FocusDirection.Left) cancelFocusChange() }
                            },
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                        ) {
                            items(later.distinctBy { it.id }, key = { it.id }) { g ->
                                LaterCard(
                                    g, SportsModel.laterLabel(g.startAt, Instant.now(), zone, h24),
                                    Modifier.width(220.dp),
                                    onFocus = { selectedId = g.id },
                                    onClick = { g.channels.firstOrNull()?.let { play(nav, it, g) } },
                                )
                            }
                        }
                    }
                }
                if (finals.isNotEmpty()) {
                    item(key = "finals-heading") {
                        Text("Finals", style = MaterialTheme.typography.headlineSmall, color = brand.text, modifier = Modifier.padding(top = 4.dp))
                    }
                    item(key = "finals-row") {
                        LazyRow(
                            Modifier.focusRestorer().focusProperties {
                                onExit = { if (requestedFocusDirection == FocusDirection.Left) cancelFocusChange() }
                            },
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                        ) {
                            items(finals.distinctBy { it.id }, key = { "final-" + it.id }) { g ->
                                FinalCard(
                                    g, st, Modifier.width(260.dp),
                                    onFocus = { selectedId = g.id },
                                    onClick = { SportsModel.replayable(g).firstOrNull()?.let { play(nav, it, g) } },
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(20.dp))
            Box(Modifier.weight(0.38f).fillMaxHeight().padding(bottom = 24.dp)) {
                if (selected != null) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(brand.surface)
                            .verticalScroll(rememberScrollState()).padding(20.dp),
                    ) { GamePanel(selected, v, st) { c -> play(nav, c, selected) } }
                }
            }
        }
    }
}

/** The filter chips (and All teams…), with Hide scores at the right. */
@Composable
private fun FilterBar(st: SportsState, modifier: Modifier = Modifier) {
    val v = st.view
    val phone = LocalPhone.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(
            Modifier.weight(1f).focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(SportsModel.filters(v), key = { SportsModel.filterLabel(it) }) { f ->
                val label = if (f == Filter.LiveNow) "● Live now" else SportsModel.filterLabel(f)
                CategoryChip(label, st.filter == f) { st.filter = f }
            }
            item(key = "all-teams") { CategoryChip("All teams…", false) { st.teamsOpen = true } }
        }
        if (!phone) {
            Spacer(Modifier.width(16.dp))
            HideScoresSwitch(st)
        }
    }
}

@Composable
private fun HideScoresSwitch(st: SportsState) {
    val brand = LocalBrand.current
    val toggle = { st.saveHide(!st.hide) }
    Surface(
        onClick = toggle,
        modifier = Modifier.tap(toggle).semantics { role = Role.Switch },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = brand.text,
            focusedContainerColor = brand.focus, focusedContentColor = brand.background,
        ),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Hide scores", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(10.dp))
            Switch(checked = st.hide, onCheckedChange = null, colors = switchColors())
        }
    }
}

@Composable
private fun switchColors() = LocalBrand.current.let { b ->
    SwitchDefaults.colors(
        checkedThumbColor = b.text, checkedTrackColor = b.action,
        uncheckedThumbColor = b.textMuted, uncheckedTrackColor = b.surfaceRaised,
    )
}

/** A TV game card: the panel follows its focus, Select plays its first channel, a long press reveals its score. */
@Composable
private fun TvGameCard(g: SportsGame, v: SportsView, st: SportsState, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val brand = LocalBrand.current
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        onLongClick = { st.reveal(g) },
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, brand.focus), shape = shape)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = brand.surface, contentColor = brand.text,
            focusedContainerColor = brand.surfaceRaised, focusedContentColor = brand.text,
        ),
    ) { GameCardBody(g, v, st.shown(g), onChannel = null) }
}

/**
 * A game card's insides: the league and clock, both teams with their badges (and scores, unless
 * hidden), the hold-to-reveal pill, and the channels that carry it. [onChannel] makes each channel
 * name a link (a phone); a TV plays from the card or the panel.
 */
@Composable
internal fun GameCardBody(g: SportsGame, v: SportsView?, shown: Boolean, onChannel: ((SportsChannel) -> Unit)?, compact: Boolean = false) {
    val brand = LocalBrand.current
    val zone = ZoneId.systemDefault()
    val h24 = is24()
    Column(Modifier.padding(horizontal = if (LocalPhone.current) 16.dp else 12.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LeagueLabel(g.league.ifBlank { SportsModel.sportLabel(g.sport) }, Modifier.weight(1f))
            when {
                g.live && g.scored -> {
                    LiveBadge()
                    SportsModel.status(g, shown)?.let {
                        Spacer(Modifier.width(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1)
                    }
                }
                g.live -> Text(SportsModel.guideHeader(g, zone, h24), style = MaterialTheme.typography.bodySmall, fontSize = 11.sp, color = brand.textMuted, maxLines = 1)
                g.state == "post" -> Text(SportsModel.finalStatus(g, shown, Instant.now(), zone, h24), style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1)
                else -> Text(SportsModel.laterLabel(g.startAt, Instant.now(), zone, h24), style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1)
            }
        }
        Spacer(Modifier.height(if (compact) 6.dp else 10.dp))
        for (t in g.teams.take(2)) {
            TeamLine(t, SportsModel.score(g, t, shown), if (compact) 26.dp else 30.dp)
            Spacer(Modifier.height(6.dp))
        }
        if (!shown && SportsModel.hasScore(g)) {
            HiddenPill(Modifier.padding(top = 2.dp, bottom = 4.dp))
        }
        if (!compact) {
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(brand.textMuted.copy(alpha = 0.25f)))
        }
        val note = SportsModel.noScoreNote(v, g)
        val channels = playable(g).let { if (compact) it.take(1) else it.take(3) }
        val text = buildAnnotatedString {
            note?.let { append(it); if (channels.isNotEmpty()) append(" · ") }
            channels.forEachIndexed { i, c ->
                append(if (i == 0) "On " else " · ")
                val label = listOfNotNull(c.channel.number?.let { n -> if (n % 1.0 == 0.0) n.toLong().toString() else n.toString() }, c.channel.title).joinToString(" ")
                val style = if (i == 0) SpanStyle(color = brand.text, fontWeight = FontWeight.Bold) else SpanStyle(color = brand.textMuted)
                if (onChannel != null) {
                    withLink(LinkAnnotation.Clickable("ch-$i") { onChannel(c) }) { withStyle(style) { append(label) } }
                } else {
                    withStyle(style) { append(label) }
                }
            }
        }
        if (text.isNotEmpty()) {
            Text(text, style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LeagueLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = LocalBrand.current.highlight, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier,
    )
}

/** One team: badge, name, ★ when followed, and the score at the right. */
@Composable
private fun TeamLine(t: SportsTeam, score: String?, badge: Dp) {
    val brand = LocalBrand.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        TeamBadge(t.name, t.abbr, t.color, badge, t.logo)
        Spacer(Modifier.width(10.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(t.name, style = MaterialTheme.typography.titleMedium, fontSize = if (LocalPhone.current) 16.sp else 15.sp, color = brand.text, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (t.followed) Text(" ★", style = MaterialTheme.typography.titleMedium, color = brand.highlight)
        }
        if (score != null) {
            Text(score, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = brand.text, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/**
 * A team's round badge: its logo on a light disc when the server has one (server 1.18.0, asked
 * for at the smallest size that covers the badge and prefetched with the games, so it's there in
 * the first frame), else its letters in cream on its color (the server's, else one from its name).
 * A logo the server can't get answers 404 with a transparent placeholder: the letters stay.
 */
@Composable
internal fun TeamBadge(name: String, abbr: String?, color: String?, size: Dp, logo: String? = null) {
    val brand = LocalBrand.current
    val letters = SportsModel.abbr(name, abbr)
    val px = with(LocalDensity.current) { size.roundToPx() }
    val path = remember(logo, px) { SportsModel.logoPath(logo, px) }
    val painter = if (path != null) {
        val services = LocalServices.current
        val context = LocalContext.current
        val request = remember(path) { squareRequest(context, services, path, SportsModel.logoSize(path)) }
        coil3.compose.rememberAsyncImagePainter(request, services.images, contentScale = ContentScale.Fit)
    } else null
    val state = painter?.state?.collectAsState()?.value
    val loaded = state is coil3.compose.AsyncImagePainter.State.Success
    Box(
        Modifier.size(size).clip(CircleShape).background(if (loaded) LogoDisc else Color(SportsModel.badgeColor(name, color)))
            .semantics { contentDescription = name }.testTag(if (loaded) "team-logo" else "team-letters"),
        contentAlignment = Alignment.Center,
    ) {
        if (loaded && painter != null) {
            androidx.compose.foundation.Image(painter, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(size * 0.16f))
        } else {
            val fontSize = (size.value * if (letters.length > 3) 0.26f else 0.32f).sp
            Text(letters, color = brand.text, fontSize = fontSize, fontWeight = FontWeight.Bold, fontFamily = io.github.reeltinee.app.ui.BricolageDisplay, maxLines = 1)
        }
    }
}

/** The light disc a logo sits on: most logos are drawn for a white page. */
private val LogoDisc = Color(0xFFF2EFE8)

/** "Score hidden · hold to reveal" in a dashed outline. */
@Composable
private fun HiddenPill(modifier: Modifier = Modifier) {
    val brand = LocalBrand.current
    val line = brand.textMuted.copy(alpha = 0.7f)
    Text(
        "Score hidden · hold to reveal", style = MaterialTheme.typography.bodySmall, color = brand.textMuted,
        modifier = modifier.dashed(line, 8.dp).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** A dashed outline with rounded corners. */
private fun Modifier.dashed(color: Color, radius: Dp): Modifier = drawBehind {
    drawRoundRect(
        color = color, cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
    )
}

/** A later game: its time, the two teams, and the channel. */
@Composable
private fun LaterCard(g: SportsGame, time: String, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val brand = LocalBrand.current
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.tap(onClick).onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, brand.focus), shape = shape)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = brand.surface, contentColor = brand.text,
            focusedContainerColor = brand.surfaceRaised, focusedContentColor = brand.text,
        ),
    ) { LaterBody(g, time) }
}

@Composable
private fun LaterBody(g: SportsGame, time: String) {
    val brand = LocalBrand.current
    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(time, style = MaterialTheme.typography.titleMedium.copy(fontFamily = io.github.reeltinee.app.ui.BricolageDisplay, fontWeight = FontWeight.Bold), color = brand.highlight)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TeamBadge(g.away.name, g.away.abbr, g.away.color, 20.dp, g.away.logo)
            Spacer(Modifier.width(6.dp))
            Text(g.away.shortName, style = MaterialTheme.typography.bodyMedium, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Text(if (g.homeKnown) "  at  " else "  vs  ", style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
            TeamBadge(g.home.name, g.home.abbr, g.home.color, 20.dp, g.home.logo)
            Spacer(Modifier.width(6.dp))
            Text(g.home.shortName, style = MaterialTheme.typography.bodyMedium, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        Spacer(Modifier.height(4.dp))
        g.channels.firstOrNull()?.let {
            Text("On ${it.channel.title}", style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A game that's over: Select plays it from the start where a channel kept it, a long press reveals its score. */
@Composable
private fun FinalCard(g: SportsGame, st: SportsState, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val brand = LocalBrand.current
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        onLongClick = { st.reveal(g) },
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, brand.focus), shape = shape)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = brand.surface, contentColor = brand.text,
            focusedContainerColor = brand.surfaceRaised, focusedContentColor = brand.text,
        ),
    ) { FinalBody(g, st.shown(g)) }
}

/**
 * A final's insides: the league and its result (or only when it started, while scores are hidden),
 * both teams with the winner in bold, and where it replays from the start.
 */
@Composable
private fun FinalBody(g: SportsGame, shown: Boolean) {
    val brand = LocalBrand.current
    val zone = ZoneId.systemDefault()
    val h24 = is24()
    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LeagueLabel(g.league.ifBlank { SportsModel.sportLabel(g.sport) }, Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            Text(SportsModel.finalStatus(g, shown, Instant.now(), zone, h24), style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1)
        }
        Spacer(Modifier.height(6.dp))
        for (t in g.teams.take(2)) {
            val score = SportsModel.score(g, t, shown)
            val won = shown && t.winner
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                TeamBadge(t.name, t.abbr, t.color, 20.dp, t.logo)
                Spacer(Modifier.width(8.dp))
                Text(
                    t.shortName + if (t.followed) " ★" else "", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (won) FontWeight.Bold else FontWeight.Normal),
                    color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                if (score != null) {
                    Text(score, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (won) FontWeight.Bold else FontWeight.Normal), color = if (won) brand.text else brand.textMuted)
                }
            }
        }
        if (!shown && SportsModel.hasScore(g)) HiddenPill(Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(4.dp))
        Text(SportsModel.replayLine(g), style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The focused game in full: league and clock, the big score with both badges, the quick stats
 * (when scores show), then every channel of the person's that carries it; Select plays one.
 */
@Composable
private fun GamePanel(g: SportsGame, v: SportsView, st: SportsState, onPlay: (SportsChannel) -> Unit) {
    val brand = LocalBrand.current
    val client = LocalServices.current.client
    val shown = st.shown(g)
    val zone = ZoneId.systemDefault()
    val h24 = is24()
    // The stats of the game in view only, asked again after each load (a live game's change).
    var stats by remember { mutableStateOf<SportsStats?>(null) }
    LaunchedEffect(g.event, shown, st.loads) {
        if (!SportsModel.wantsStats(g, shown)) { stats = null; return@LaunchedEffect }
        if (stats?.event != g.event) stats = null
        // A pause, so moving across the cards doesn't ask for each one's stats.
        delay(300)
        runCatching { client.sportsStats(g.event!!) }.onSuccess { stats = it }.onFailure { if (it is CancellationException) throw it }
    }
    val header = listOfNotNull(
        g.league.ifBlank { SportsModel.sportLabel(g.sport) },
        when {
            g.live && g.scored -> SportsModel.status(g, shown)
            g.live -> "from the guide"
            g.state == "post" -> SportsModel.finalStatus(g, shown, Instant.now(), zone, h24)
            else -> SportsModel.laterLabel(g.startAt, Instant.now(), zone, h24)
        },
    ).joinToString(" · ")
    LeagueLabel(header)
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PanelTeam(g.away)
        val away = SportsModel.score(g, g.away, shown)
        val home = SportsModel.score(g, g.home, shown)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            when {
                away != null || home != null -> {
                    val style = MaterialTheme.typography.displayMedium
                    BasicText(
                        text = "${away ?: "–"} – ${home ?: "–"}",
                        style = style.copy(color = brand.text, textAlign = TextAlign.Center),
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = style.fontSize),
                        modifier = Modifier.testTag("sports.score"),
                    )
                }
                !shown && SportsModel.hasScore(g) -> HiddenPill()
                else -> Text(if (g.homeKnown) "at" else "vs", style = MaterialTheme.typography.headlineSmall, color = brand.textMuted)
            }
        }
        PanelTeam(g.home)
    }
    stats?.takeIf { shown && it.event == g.event }?.stats?.take(4)?.let { list ->
        Spacer(Modifier.height(10.dp))
        for (s in list) StatBar(s.label, s.away, s.home, s.awayShare.toFloat(), Color(SportsModel.badgeColor(g.away)), Color(SportsModel.badgeColor(g.home)))
    }
    Spacer(Modifier.height(16.dp))
    val over = g.state == "post"
    val channels = playable(g)
    Text(if (over) "Start over" else "Watch on your channels", style = MaterialTheme.typography.titleLarge.copy(fontFamily = io.github.reeltinee.app.ui.BricolageDisplay), color = brand.text)
    Spacer(Modifier.height(8.dp))
    if (channels.isEmpty()) {
        Text(
            if (over) "None of your channels kept this game to replay." else "None of your channels shows this game.",
            style = MaterialTheme.typography.bodySmall, color = brand.textMuted,
        )
    }
    for (c in channels) {
        ChannelRow(c) { onPlay(c) }
        Spacer(Modifier.height(8.dp))
    }
    Text(SportsModel.footnote(v), style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
    st.saveError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = brand.accentText, modifier = Modifier.padding(top = 6.dp)) }
}

@Composable
private fun PanelTeam(t: SportsTeam) {
    val brand = LocalBrand.current
    Column(Modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TeamBadge(t.name, t.abbr, t.color, 56.dp, t.logo)
        Spacer(Modifier.height(4.dp))
        Text(t.shortName + if (t.followed) " ★" else "", style = MaterialTheme.typography.bodyMedium, color = brand.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A quick stat: away value, label, home value, and a bar split in the teams' colors. */
@Composable
private fun StatBar(label: String, away: String, home: String, awayShare: Float, awayColor: Color, homeColor: Color) {
    val brand = LocalBrand.current
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(away, style = MaterialTheme.typography.bodyMedium, color = brand.text)
            Text(label, style = MaterialTheme.typography.bodyMedium, color = brand.textMuted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text(home, style = MaterialTheme.typography.bodyMedium, color = brand.text)
        }
        Spacer(Modifier.height(3.dp))
        val share = awayShare.coerceIn(0.02f, 0.98f)
        Row(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))) {
            Box(Modifier.weight(share).fillMaxHeight().background(awayColor))
            Spacer(Modifier.width(2.dp))
            Box(Modifier.weight(1f - share).fillMaxHeight().background(homeColor))
        }
    }
}

/** A channel that shows the game: number, name, the guide's program; Select (or a tap) plays it live. */
@Composable
private fun ChannelRow(c: SportsChannel, onPlay: () -> Unit) {
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onPlay,
        modifier = Modifier.fillMaxWidth().tap(onPlay),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = brand.surfaceRaised, contentColor = brand.text,
            focusedContainerColor = brand.action, focusedContentColor = brand.actionText,
        ),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(c.channel.asChannel().numberText ?: "", style = MaterialTheme.typography.titleLarge.copy(fontFamily = io.github.reeltinee.app.ui.BricolageDisplay), modifier = Modifier.width(52.dp))
            Column(Modifier.weight(1f)) {
                Text(c.channel.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (c.title.isNotBlank()) Text(c.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (phone) Text("▶", style = MaterialTheme.typography.titleMedium)
        }
    }
}

// Following

/** All teams…: every team the server knows from the games, to follow or unfollow. */
@Composable
private fun TeamsDialog(st: SportsState) {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    var teams by remember { mutableStateOf<List<SportsTeamEntry>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        nav.load { client.sportsTeams() }.onSuccess { teams = it }.onFailure { error = it.message ?: "Couldn't load the teams." }
    }
    val colors = ListItemDefaults.colors(
        containerColor = brand.surface, contentColor = brand.text,
        focusedContainerColor = brand.focus, focusedContentColor = brand.background,
        selectedContainerColor = brand.surfaceRaised, selectedContentColor = brand.text,
    )
    Dialog(onDismissRequest = { st.teamsOpen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(if (LocalPhone.current) 0.92f else 0.5f).heightIn(max = 560.dp)
                .background(brand.background, RoundedCornerShape(20.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Teams to follow", color = brand.text, style = MaterialTheme.typography.titleLarge)
            Text("Followed teams' games are under ★ My teams, on every device.", color = brand.textMuted, style = MaterialTheme.typography.bodySmall)
            val list = teams
            // The remote starts on the first team once the list is in.
            val first = remember { FocusRequester() }
            if (!list.isNullOrEmpty() && !LocalPhone.current) {
                LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
            }
            when {
                list == null -> Text(error ?: "Loading…", color = brand.textMuted, style = MaterialTheme.typography.bodyMedium)
                list.isEmpty() -> Text("No teams in the games on your channels this week.", color = brand.textMuted, style = MaterialTheme.typography.bodyMedium)
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(list) { i, t ->
                        val on = SportsModel.isFollowed(st.followed, t.name)
                        val toggle = { st.toggle(t.toFollowed()) }
                        ListItem(
                            selected = on, onClick = toggle, colors = colors,
                            modifier = Modifier.tap(toggle).then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                            leadingContent = { TeamBadge(t.name, t.abbr, t.color, 32.dp, t.logo) },
                            headlineContent = { Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(t.league?.takeIf { it.isNotBlank() } ?: SportsModel.sportLabel(t.sport), maxLines = 1) },
                            trailingContent = { Switch(checked = on, onCheckedChange = null, colors = switchColors()) },
                        )
                    }
                }
            }
            st.saveError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = brand.accentText) }
        }
    }
}

// Phone and tablet

/** A tap, and a long press (Hide scores' reveal), for touch. */
internal fun Modifier.press(onTap: () -> Unit, onLongPress: () -> Unit): Modifier = composed {
    val tap by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLongPress)
    pointerInput(Unit) { detectTapGestures(onTap = { tap() }, onLongPress = { long() }) }
}

@Composable
private fun PhoneSports(st: SportsState, v: SportsView) {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val live = remember(v, st.filter) { SportsModel.live(v, st.filter) }
    val later = remember(v, st.filter) { SportsModel.later(v, st.filter) }
    val finals = remember(v, st.filter) { SportsModel.finals(v, st.filter) }
    var sheet by remember { mutableStateOf<String?>(null) }
    // A tablet, or a phone held sideways: two columns of cards.
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val columns = if (width >= 600.dp) 2 else 1
    val zone = ZoneId.systemDefault()
    val h24 = is24()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "followed") { FollowedRow(st) }
        item(key = "filters") { FilterBar(st) }
        item(key = "hide") { HideScoresCard(st) }
        item(key = "live-heading") {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Live now", style = MaterialTheme.typography.headlineSmall, color = brand.text, modifier = Modifier.weight(1f))
                Text("${live.size} on your channels", style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
            }
        }
        if (live.isEmpty()) {
            item(key = "live-none") {
                Text(
                    if (st.filter == Filter.MyTeams && st.followed.isEmpty()) "Tap + Follow to pick your teams."
                    else "No games on your channels right now.",
                    style = MaterialTheme.typography.bodyMedium, color = brand.textMuted,
                )
            }
        }
        items(live.distinctBy { it.id }.chunked(columns), key = { row -> "live-" + row.joinToString("|") { it.id } }) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (g in row) {
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(brand.surface)
                            .press(onTap = { sheet = g.id }, onLongPress = { st.reveal(g) }),
                    ) { GameCardBody(g, v, st.shown(g), onChannel = { c -> play(nav, c, g) }) }
                }
                if (row.size < columns) Spacer(Modifier.weight(1f))
            }
        }
        if (later.isNotEmpty()) {
            item(key = "later-heading") { Text("Later today", style = MaterialTheme.typography.headlineSmall, color = brand.text) }
            items(later.distinctBy { it.id }.chunked(columns), key = { row -> "later-" + row.joinToString("|") { it.id } }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (g in row) {
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(brand.surface).tap { sheet = g.id }) {
                            LaterBody(g, SportsModel.laterLabel(g.startAt, Instant.now(), zone, h24))
                        }
                    }
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (finals.isNotEmpty()) {
            item(key = "finals-heading") { Text("Finals", style = MaterialTheme.typography.headlineSmall, color = brand.text) }
            items(finals.distinctBy { it.id }.chunked(columns), key = { row -> "finals-" + row.joinToString("|") { it.id } }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (g in row) {
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(brand.surface)
                                .press(onTap = { sheet = g.id }, onLongPress = { st.reveal(g) }),
                        ) { FinalBody(g, st.shown(g)) }
                    }
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    val open = v.games.firstOrNull { it.id == sheet } ?: v.finals?.firstOrNull { it.id == sheet }
    if (open != null) GameSheet(open, v, st) { sheet = null }
}

/** The followed teams as circles across the top, then a dashed "+ Follow". */
@Composable
private fun FollowedRow(st: SportsState) {
    val brand = LocalBrand.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(st.followed) { t ->
            Column(Modifier.width(60.dp).tap { st.filter = Filter.MyTeams }, horizontalAlignment = Alignment.CenterHorizontally) {
                TeamBadge(t.name, t.abbr, t.color, 52.dp)
                Spacer(Modifier.height(4.dp))
                Text(t.name.split(' ').last(), style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), color = brand.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        item(key = "follow") {
            Column(
                Modifier.width(60.dp).tap { st.teamsOpen = true }.semantics { role = Role.Button },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(52.dp).dashed(brand.text, 26.dp), contentAlignment = Alignment.Center) {
                    Text("+", style = MaterialTheme.typography.titleLarge, color = brand.text)
                }
                Spacer(Modifier.height(4.dp))
                Text("Follow", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), color = brand.textMuted, maxLines = 1)
            }
        }
    }
}

/** Hide scores as a card with a switch: "For you, on every device". */
@Composable
private fun HideScoresCard(st: SportsState) {
    val brand = LocalBrand.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(brand.surface).tap { st.saveHide(!st.hide) }
            .semantics(mergeDescendants = true) { role = Role.Switch }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Hide scores", style = MaterialTheme.typography.titleMedium, color = brand.text)
            Text("For you, on every device", style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
        }
        Switch(checked = st.hide, onCheckedChange = null, colors = switchColors())
    }
    st.saveError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = brand.accentText, modifier = Modifier.padding(top = 6.dp)) }
}

/** A game on a phone: the score, quick stats and channels, as a sheet over the list. */
@Composable
private fun GameSheet(g: SportsGame, v: SportsView, st: SportsState, onDismiss: () -> Unit) {
    val brand = LocalBrand.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().tap(onDismiss), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 640.dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(brand.surface).press(onTap = {}, onLongPress = { st.reveal(g) })
                    .verticalScroll(rememberScrollState()).padding(20.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(brand.textMuted.copy(alpha = 0.5f)))
                Spacer(Modifier.height(12.dp))
                val nav = LocalNav.current
                // The sheet is a window of its own: it closes before the player opens under it.
                GamePanel(g, v, st) { c -> onDismiss(); play(nav, c, g) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/**
 * A Games on now card on Home: the league and clock, both teams (scores unless hidden), and the
 * best channel. Select plays that channel; a long press reveals a hidden score.
 */
@Composable
internal fun HomeGameCard(g: SportsGame, v: SportsView?, shown: Boolean, modifier: Modifier, onFocus: () -> Unit, onReveal: () -> Unit, onClick: () -> Unit) {
    val brand = LocalBrand.current
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        onLongClick = onReveal,
        modifier = modifier.width(300.dp).press(onTap = onClick, onLongPress = onReveal).onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, brand.focus), shape = shape)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = brand.surface, contentColor = brand.text,
            focusedContainerColor = brand.surfaceRaised, focusedContentColor = brand.text,
        ),
    ) { GameCardBody(g, v, shown, onChannel = null, compact = true) }
}

/** Home's lead line for a focused game: "Gulls at Foxes". */
internal fun gameTitle(g: SportsGame): String = "${g.away.shortName} ${if (g.homeKnown) "at" else "vs"} ${g.home.shortName}"
