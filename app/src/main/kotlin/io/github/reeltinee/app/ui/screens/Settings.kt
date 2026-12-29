package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import io.github.reeltinee.app.BuildConfig
import io.github.reeltinee.app.Session
import io.github.reeltinee.app.ThemeChoice
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.HomeRowPref
import io.github.reeltinee.app.api.ServerCompat
import io.github.reeltinee.app.playback.AutoSkip
import io.github.reeltinee.app.playback.HdrSubtitles
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.Help
import io.github.reeltinee.app.ui.HelpQrDialog
import io.github.reeltinee.app.ui.DeviceWord
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.tap
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceButtonRow
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.LocalBrand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(session: Session) {
    val brand = LocalBrand.current
    val scope = rememberCoroutineScope()
    val colors = ListItemDefaults.colors(
        containerColor = brand.surface.copy(alpha = 0.5f), contentColor = brand.text,
        focusedContainerColor = brand.focus, focusedContentColor = brand.background,
        selectedContainerColor = brand.surfaceRaised, selectedContentColor = brand.text,
    )
    val phone = LocalPhone.current
    val context = LocalContext.current
    // Help: a phone opens the website's help pages; a TV (or a phone with no browser) shows their QR code.
    var showHelp by remember { mutableStateOf(false) }
    if (showHelp) HelpQrDialog { showHelp = false }
    val client = LocalServices.current.client
    // The person's Home rows, in order; null from a server before 1.11.0 (the section stays out).
    var rows by remember { mutableStateOf<List<HomeRowPref>?>(null) }
    // The server's whole list, rows this app doesn't list included: what a change is merged into (HomeRowOrder.merge).
    var serverRows by remember { mutableStateOf<List<HomeRowPref>>(emptyList()) }
    var rowsError by remember { mutableStateOf<String?>(null) }
    // Games on now is listed only for a server with the sports view; Featured lists and Collections
    // only once the server's list names them (an older one couldn't keep a choice of them).
    val sports = io.github.reeltinee.app.ui.LocalSportsAvailable.current
    val known = HomeRowOrder.forServer(sports)
    fun knownBy(server: List<HomeRowPref>) = HomeRowOrder.forServer(sports, server.map { it.id })
    // Skip intros automatically: "default", "on" or "off"; null from a server before 1.16.0 (the section stays out).
    var autoSkip by remember { mutableStateOf<String?>(null) }
    var autoSkipDefault by remember { mutableStateOf<Boolean?>(null) }
    var autoSkipError by remember { mutableStateOf<String?>(null) }
    // Saves one at a time, newest wins: a quick second change can't be undone by the first's reply.
    val rowsSave = remember(client) { LatestSave<List<HomeRowPref>?>(null) }
    var clock by remember(client) { mutableStateOf<String?>(null) }
    var clockError by remember(client) { mutableStateOf(false) }
    val clockSave = remember(client) { LatestSave("") }
    val autoSkipSave = remember(client) { LatestSave<String?>(null) }
    val nav = LocalNav.current
    // A lost sign-in signs the app out, as after any other call, not "Couldn't save".
    val signedOut = { e: Exception -> if (e is ClientError.SignedOut) nav.onError(e) }
    // The profile's languages (a newer server); device-local playback choices.
    val languages = remember(client) {
        LanguageSettingsState(scope, save = { client.setLanguages(it.audio, it.subtitles, it.mode ?: io.github.reeltinee.app.playback.LanguagePrefs.OFF) }, failed = { e -> signedOut(e) })
    }
    val playerPrefs = io.github.reeltinee.app.playback.PlayerPrefs.get(androidx.compose.ui.platform.LocalContext.current)
    LaunchedEffect(client, known) {
        val prefs = try { client.preferences() } catch (e: CancellationException) { throw e } catch (e: Exception) { signedOut(e); null }
        languages.load(prefs)
        clock = prefs?.clock
        clockSave.reset(clock.orEmpty())
        rows = prefs?.homeRows?.let { HomeRowOrder.resolve(it, knownBy(it)) }
        serverRows = prefs?.homeRows.orEmpty()
        autoSkip = prefs?.autoSkipIntros?.takeIf { it in AutoSkip.CHOICES }
        autoSkipDefault = prefs?.autoSkipIntrosDefault
        rowsSave.reset(rows)
        autoSkipSave.reset(autoSkip)
    }
    fun saveClock(next: String) {
        if (clock == next) return
        clock = next
        clockError = false
        val n = clockSave.ask()
        scope.launch {
            clockSave.send(n, next, signedOut) { client.setClock(it) }?.let {
                clock = it
                clockError = true
            }
        }
    }
    // Saves the auto-skip choice and shows it at once; a failed save puts the old one back.
    fun saveAutoSkip(next: String) {
        val before = autoSkip ?: return
        if (next == before) return
        autoSkip = next
        autoSkipError = null
        val n = autoSkipSave.ask()
        scope.launch {
            autoSkipSave.send(n, next, signedOut) { client.setAutoSkipIntros(it!!).autoSkipIntrosDefault?.let { d -> autoSkipDefault = d } }?.let {
                autoSkip = it
                autoSkipError = "Couldn't save. Try again."
            }
        }
    }
    // Saves [next] (null: back to the default) and shows it at once; a failed save puts the old list back.
    fun saveRows(next: List<HomeRowPref>?) {
        val before = rows ?: return
        if (next != null && next == before) return
        // The default, with the rows only a newer server has when this one listed them.
        val shown = next ?: HomeRowOrder.resolve(
            HomeRowOrder.DEFAULT.filter { it !in HomeRowOrder.NEED_SERVER || serverRows.any { s -> s.id == it } }.map { HomeRowPref(it) }, knownBy(serverRows),
        )
        rows = shown
        rowsError = null
        val n = rowsSave.ask()
        scope.launch {
            // What the server took is kept as shown (the default resolved), for a later failure to go back to.
            rowsSave.send(n, shown, signedOut) {
                client.setHomeRows(next?.let { HomeRowOrder.merge(it, serverRows) }).homeRows?.let { serverRows = it }
            }?.let {
                rows = it
                rowsError = "Couldn't save your Home rows. Try again."
            }
        }
    }
    val guideCategories = LocalGuideCategories.current
    LaunchedEffect(guideCategories) { guideCategories.checkSupport() }
    val openGuideCategories = { nav.open(Route.GuideCategories) }
    val live = LocalLiveTvPrefs.current
    var signingOut by remember { mutableStateOf(false) }
    if (signingOut) {
        SignOutDialog(
            everyone = session.people.size > 1, dismiss = { signingOut = false },
            switchProfile = { session.openPanel() },
            // On a Kids profile the grown-up's PIN comes next, and signs out itself.
            signOut = { if (session.maySignOut()) scope.launch { session.signOut() } },
        )
    }
    Row(Modifier.fillMaxSize().padding(horizontal = Gutter, vertical = 16.dp)) {
        LazyColumn((if (phone) Modifier.fillMaxWidth() else Modifier.width(520.dp)).testTag("settings.list"), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            item { Header(if (session.household) "Profiles" else "People on this $DeviceWord") }
            // One item, so every row is composed and Down from any button can reach the next row.
            item(key = "people") {
                PeopleSettings(session) { focus ->
                    val toggle = { session.chooseAskOnLaunch(!session.askOnLaunch) }
                    ListItem(
                        selected = false, onClick = toggle, colors = colors, modifier = Modifier.focusRequester(focus).tap(toggle),
                        headlineContent = { Text("Ask who's watching when the app opens") },
                        supportingContent = { Text("Off: the app opens as the last person, and asks only for their PIN.") },
                        trailingContent = { Switch(checked = session.askOnLaunch, onCheckedChange = null) },
                    )
                    // Off by default: after about four hours with nothing pressed, ask again.
                    val idle = { session.chooseAskAfterIdle(!session.askAfterIdle) }
                    ListItem(
                        selected = false, onClick = idle, colors = colors, modifier = Modifier.tap(idle).testTag("settings.askAfterIdle"),
                        headlineContent = { Text("Ask who's watching after 4 hours idle") },
                        supportingContent = { Text("With more than one person here: nothing pressed for about 4 hours, and the app asks again.") },
                        trailingContent = { Switch(checked = session.askAfterIdle, onCheckedChange = null) },
                    )
                }
            }
            item { Header("Appearance") }
            ThemeChoice.entries.forEach { t ->
                item {
                    ListItem(
                        selected = session.theme == t, onClick = { session.chooseTheme(t) }, colors = colors, modifier = Modifier.tap { session.chooseTheme(t) },
                        headlineContent = { Text(t.label) },
                        trailingContent = { SelectionMark(session.theme == t) },
                    )
                }
            }
            clock?.let { current ->
                item { Subheading("Clock") }
                for ((value, label) in listOf("" to "Same as this device", "12" to "12-hour", "24" to "24-hour")) {
                    item(key = "clock-$value") {
                        val choose = { saveClock(value) }
                        ListItem(
                            selected = current == value, onClick = choose, colors = colors,
                            modifier = Modifier.tap(choose).testTag("settings.clock.$value"),
                            headlineContent = { Text(label) },
                            trailingContent = { SelectionMark(current == value) },
                        )
                    }
                }
                if (clockError) item { Text("Couldn't save the clock setting. Try again.", color = brand.accentText) }
            }
            item(key = "playback-header") { Header("Playback") }
            // Subtitles: how bright they draw over HDR video on an HDR screen (HdrSubtitles).
            item { Subheading("Subtitle brightness in HDR") }
            item { Text("White subtitles can glare over an HDR picture. While HDR video plays on an HDR screen, subtitle text is dimmed to this.", style = MaterialTheme.typography.bodySmall, color = brand.textMuted) }
            HdrSubtitles.CHOICES.forEach { percent ->
                item(key = "hdr-subtitles-$percent") {
                    val choose = { session.chooseHdrSubtitleBrightness(percent) }
                    ListItem(
                        selected = session.hdrSubtitleBrightness == percent, onClick = choose, colors = colors, modifier = Modifier.tap(choose).testTag("settings.hdr-subtitles.$percent"),
                        headlineContent = { Text(if (percent == HdrSubtitles.DEFAULT) "$percent% (default)" else "$percent%") },
                        trailingContent = { SelectionMark(session.hdrSubtitleBrightness == percent) },
                    )
                }
            }
            languageSettings(languages, colors)
            nightModeSetting(playerPrefs, colors)
            autoSkip?.let { current ->
                item { Subheading("Skip intros automatically") }
                item { Text("When an episode's intro starts, skip to its end, with Undo to go back. Off, a Skip intro button shows instead.", style = MaterialTheme.typography.bodySmall, color = brand.textMuted) }
                AutoSkip.CHOICES.forEach { choice ->
                    item(key = "auto-skip-$choice") {
                        ListItem(
                            selected = current == choice, onClick = { saveAutoSkip(choice) }, colors = colors, modifier = Modifier.tap { saveAutoSkip(choice) },
                            headlineContent = { Text(AutoSkip.choiceLabel(choice, autoSkipDefault)) },
                            trailingContent = { SelectionMark(current == choice) },
                        )
                    }
                }
                autoSkipError?.let { item { Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.accentText) } }
            }
            item { Header("Live TV") }
            liveDelaySettings(playerPrefs, colors)
            if (live != null && !phone) {
                item { Subheading("Open Live TV On") }
                LiveTvPrefs.STARTS.forEach { start ->
                    item(key = "live-start-$start") {
                        ListItem(
                            selected = live.start == start, onClick = { live.chooseStart(start) }, colors = colors, modifier = Modifier.tap { live.chooseStart(start) },
                            headlineContent = { Text(start) },
                            trailingContent = { SelectionMark(live.start == start) },
                        )
                    }
                }
            }
            // The guide's categories (server 1.17.1): their own screen, as a source can send hundreds.
            if (guideCategories.supported == true) {
                item {
                    ListItem(
                        selected = false, onClick = openGuideCategories, colors = colors, modifier = Modifier.tap(openGuideCategories),
                        headlineContent = { Text("Guide categories") },
                        supportingContent = { Text("Choose which categories the guide lists and in what order.") },
                    )
                }
            }
            rows?.let { current ->
                item { Header("Home rows") }
                item { Text("Choose and reorder rows in Suggestions, Continue watching and Live TV across your devices.", style = MaterialTheme.typography.bodySmall, color = brand.textMuted) }
                current.forEachIndexed { i, row ->
                    item(key = "home-row-${row.id}") {
                        HomeRowItem(row, first = i == 0, last = i == current.lastIndex, colors = colors,
                            onShow = { saveRows(HomeRowOrder.setHidden(current, row.id, !row.hidden)) },
                            onMove = { delta -> saveRows(HomeRowOrder.move(current, row.id, delta)) })
                    }
                }
                item {
                    ListItem(
                        selected = false, onClick = { saveRows(null) }, colors = colors, modifier = Modifier.tap { saveRows(null) },
                        headlineContent = { Text("Reset to default") },
                        supportingContent = { Text("Every row shown, in the usual order.") },
                    )
                }
                rowsError?.let { item { Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.accentText) } }
            }
            item { Header("Server") }
            item {
                ListItem(
                    selected = false, onClick = { session.changeServer() }, colors = colors, modifier = Modifier.tap { session.changeServer() },
                    headlineContent = { Text("Change server") },
                    supportingContent = { Text(session.server.removePrefix("https://")) },
                )
            }
            item {
                ListItem(
                    selected = false, onClick = { signingOut = true }, colors = colors, modifier = Modifier.tap { signingOut = true }.testTag("settings.signOut"),
                    headlineContent = { Text(SignOutQuestion.action(session.people.size > 1)) },
                    supportingContent = { Text(if (phone) "Everyone on this $DeviceWord." else "Everyone on this TV. Sign in again with your phone.") },
                )
            }
            item { Header("About") }
            item {
                val openHelp = { if (!phone || !Help.open(context)) showHelp = true }
                ListItem(
                    selected = false, onClick = openHelp, colors = colors, modifier = Modifier.tap(openHelp).testTag("settings.help"),
                    headlineContent = { Text("Help") },
                    supportingContent = { Text(if (phone) "Short answers with the steps for each device, on ${Help.SHOWN}." else "Open short answers with the steps for this TV on your phone.") },
                )
            }
            item {
                ListItem(
                    selected = false, onClick = {}, colors = colors,
                    headlineContent = { Text("Reeltinee for Android${if (phone) "" else " TV"} ${BuildConfig.VERSION_NAME}") },
                    supportingContent = { Text("Needs a Reeltinee server ${ServerCompat.MINIMUM_VERSION} or newer. Apache License 2.0.") },
                )
            }
            // The community skip-time databases a server may take intro and credits times from (ODbL).
            item { Header("Data sources") }
            DATA_SOURCES.forEachIndexed { i, line ->
                item(key = "data-source-$i") {
                    ListItem(selected = false, onClick = {}, colors = colors, headlineContent = { Text(line, style = MaterialTheme.typography.bodyMedium) })
                }
            }
            if (phone) item { Notes(session) }
        }
        if (!phone) {
            Spacer(Modifier.width(48.dp))
            Notes(session)
        }
    }
}

/** The attribution lines the skip-time databases' license (ODbL) asks for. */
internal val DATA_SOURCES = listOf(
    "Contains data from IntroDB (introdb.app), available under the ODbL.",
    "Contains data from SkipDB (skipdb.tv), available under the ODbL.",
)

@Composable
private fun Notes(session: Session) {
    val brand = LocalBrand.current
    Column(Modifier.padding(top = 8.dp)) {
        session.unsupported?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = brand.accentText)
            Spacer(Modifier.height(16.dp))
        }
        Text("Font: Bricolage Grotesque, SIL Open Font License 1.1.", style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
        Text("Playback: AndroidX Media3, Apache License 2.0.", style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
    }
}

/**
 * One Home row: its name with a Show switch (Select toggles it), and Move up and Move down
 * below. Each is a focusable control for the D-pad and a tap target on a phone; a move that
 * can't go further does nothing.
 */
@Composable
private fun HomeRowItem(
    row: HomeRowPref, first: Boolean, last: Boolean, colors: androidx.tv.material3.ListItemColors,
    onShow: () -> Unit, onMove: (Int) -> Unit,
) {
    val brand = LocalBrand.current
    val label = HomeRowOrder.label(row.id)
    val buttonColors = ButtonDefaults.colors(
        containerColor = brand.surface.copy(alpha = 0.85f), contentColor = brand.text,
        focusedContainerColor = brand.focus, focusedContentColor = brand.background,
        disabledContainerColor = brand.surface.copy(alpha = 0.3f), disabledContentColor = brand.textMuted,
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ListItem(
            selected = false, onClick = onShow, colors = colors, modifier = Modifier.tap(onShow),
            headlineContent = { Text(label) },
            supportingContent = { Text(if (row.hidden) "Hidden" else "Shown") },
            trailingContent = { Switch(checked = !row.hidden, onCheckedChange = null) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onMove(-1) }, enabled = !first, colors = buttonColors, modifier = Modifier.tap { onMove(-1) }) { Text("Move up") }
            Button(onClick = { onMove(1) }, enabled = !last, colors = buttonColors, modifier = Modifier.tap { onMove(1) }) { Text("Move down") }
        }
    }
}

@Composable
private fun Subheading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = LocalBrand.current.text, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, color = LocalBrand.current.text, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

/** The question before signing out: for how many, and what it takes to come back. As on the Apple apps. */
internal object SignOutQuestion {
    /** [everyone]: more than one person or profile is signed in on this device. */
    fun action(everyone: Boolean): String = if (everyone) "Sign everyone out" else "Sign out"

    fun title(everyone: Boolean, device: String): String =
        if (everyone) "Sign everyone out of this $device?" else "Sign out of Reeltinee?"

    fun detail(everyone: Boolean): String =
        if (everyone) "Everyone will need to sign in again with a code." else "You'll need to sign in again with a code."
}

/** Cancel first, with the focus on a TV; then what someone here to change profiles wanted; then the sign-out. */
@Composable
private fun SignOutDialog(everyone: Boolean, dismiss: () -> Unit, switchProfile: () -> Unit, signOut: () -> Unit) {
    val safe = remember { FocusRequester() }
    ChoiceDialog(SignOutQuestion.title(everyone, DeviceWord), dismiss) {
        Text(SignOutQuestion.detail(everyone), style = MaterialTheme.typography.bodyMedium, color = LocalBrand.current.textMuted)
        ChoiceButtonRow {
            ChoiceButton("Cancel", safe, dismiss)
            if (everyone) {
                ChoiceButton("Switch profile") {
                    dismiss()
                    switchProfile()
                }
            }
            // Closed first: a sign-out may still turn into the PIN screen.
            ChoiceButton(SignOutQuestion.action(everyone)) {
                dismiss()
                signOut()
            }
        }
    }
}
