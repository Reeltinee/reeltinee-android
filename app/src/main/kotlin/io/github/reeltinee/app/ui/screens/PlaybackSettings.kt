package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemColors
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.RadioButton
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.Preferences
import io.github.reeltinee.app.playback.LanguageCodes
import io.github.reeltinee.app.playback.LanguagePrefs
import io.github.reeltinee.app.playback.PlayerPrefs
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.tap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Which list of languages: the audio's or the subtitles'. */
enum class LanguageList { Audio, Subtitles }

/** Changes to an ordered list of up to [LanguagePrefs.MAX] languages; kept apart from the screen so it can be tested. */
object LanguageEdit {
    fun add(list: List<String>, code: String): List<String> =
        if (list.size >= LanguagePrefs.MAX || list.any { LanguageCodes.same(it, code) || it == code }) list else list + code

    fun remove(list: List<String>, code: String): List<String> = list.filterNot { it == code }

    /** [code] moved [delta] places (negative: earlier); past either end it stays. */
    fun move(list: List<String>, code: String, delta: Int): List<String> {
        val i = list.indexOf(code)
        val j = i + delta
        if (i < 0 || j !in list.indices) return list
        return list.toMutableList().apply { add(j, removeAt(i)) }
    }

    /** The languages offered to add: the usual ones not in [list] yet. */
    fun available(list: List<String>): List<Pair<String, String>> =
        FirstRunModel.LANGUAGES.filter { (code, _) -> list.none { LanguageCodes.same(it, code) || it == code } }

    /** "English", or the code a newer list holds that this app doesn't name. */
    fun name(code: String): String = FirstRunModel.LANGUAGES.firstOrNull { it.first == code }?.second ?: LanguageCodes.displayName(code) ?: code

    fun modeLabel(mode: String): String = when (mode) {
        LanguagePrefs.ON -> "On"
        LanguagePrefs.AUTO -> "Automatic"
        else -> "Off"
    }

    fun modeDetail(mode: String): String? = when (mode) {
        LanguagePrefs.ON -> "In the first of your subtitle languages the video has"
        LanguagePrefs.AUTO -> "Only when the audio isn't one of your languages"
        else -> null
    }
}

/**
 * Settings › Languages: the profile's audio and subtitle languages (server preferences, a newer
 * server only; [value] stays null otherwise and the section is left out), saved whole with PATCH,
 * newest wins; a failed save puts back what the server last took.
 */
@Stable
class LanguageSettingsState(
    private val scope: CoroutineScope,
    private val save: suspend (LanguagePrefs) -> Unit,
    private val failed: (Exception) -> Unit,
) {
    var value by mutableStateOf<LanguagePrefs?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** The list whose "Add a language" choices are open. */
    var adding by mutableStateOf<LanguageList?>(null)
    /** After an add or a removal, the list whose Add row takes focus (the row pressed has gone). */
    var focusAdd by mutableStateOf<LanguageList?>(null)
    private val saves = LatestSave<LanguagePrefs?>(null)

    fun load(p: Preferences?) {
        value = p?.takeIf { LanguagePrefs.listsSupported(it) }?.let { LanguagePrefs.of(it) }?.let { it.copy(mode = it.mode ?: LanguagePrefs.OFF) }
        saves.reset(value)
    }

    fun list(which: LanguageList): List<String> = value?.let { if (which == LanguageList.Audio) it.audio else it.subtitles }.orEmpty()

    fun edit(which: LanguageList, next: List<String>) {
        val v = value ?: return
        change(if (which == LanguageList.Audio) v.copy(audio = next) else v.copy(subtitles = next))
    }

    fun chooseMode(mode: String) {
        val v = value ?: return
        if (mode in LanguagePrefs.MODES) change(v.copy(mode = mode))
    }

    private fun change(next: LanguagePrefs) {
        if (next == value) return
        value = next
        error = null
        val n = saves.ask()
        scope.launch {
            saves.send(n, next, failed) { save(it!!) }?.let {
                value = it
                error = "Couldn't save your languages. Try again."
            }
        }
    }
}

/** The Languages section's rows, in Settings' list. */
fun LazyListScope.languageSettings(state: LanguageSettingsState, colors: ListItemColors) {
    val v = state.value ?: return
    item(key = "languages-header") { SectionHeader("Languages") }
    item(key = "languages-note") {
        Text(
            "Videos start in the first of your audio languages they have. These are your profile's, on every device.",
            style = MaterialTheme.typography.bodySmall, color = LocalBrand.current.textMuted,
        )
    }
    languageList(state, LanguageList.Audio, "Audio languages", colors)
    languageList(state, LanguageList.Subtitles, "Subtitle languages", colors)
    item(key = "languages-subtitles") { SectionHeader("Subtitles", small = true) }
    LanguagePrefs.MODES.forEach { mode ->
        item(key = "languages-mode-$mode") {
            val choose = { state.chooseMode(mode) }
            ListItem(
                selected = v.mode == mode, onClick = choose, colors = colors, modifier = Modifier.tap(choose).testTag("settings.subtitles.$mode"),
                headlineContent = { Text(LanguageEdit.modeLabel(mode)) },
                supportingContent = LanguageEdit.modeDetail(mode)?.let { d -> { Text(d) } },
                trailingContent = { RadioButton(selected = v.mode == mode, onClick = null) },
            )
        }
    }
    state.error?.let { e -> item(key = "languages-error") { Text(e, style = MaterialTheme.typography.bodyMedium, color = LocalBrand.current.accentText) } }
}

private fun LazyListScope.languageList(state: LanguageSettingsState, which: LanguageList, title: String, colors: ListItemColors) {
    val key = which.name.lowercase()
    val list = state.list(which)
    item(key = "languages-$key-title") { SectionHeader(title, small = true) }
    list.forEachIndexed { i, code ->
        item(key = "languages-$key-$code") {
            LanguageRow(i + 1, LanguageEdit.name(code), first = i == 0, last = i == list.lastIndex,
                onMove = { d -> state.edit(which, LanguageEdit.move(list, code, d)) },
                onRemove = { state.edit(which, LanguageEdit.remove(list, code)); state.focusAdd = which })
        }
    }
    item(key = "languages-$key-add") {
        val focus = remember { FocusRequester() }
        LaunchedEffect(state.focusAdd) {
            if (state.focusAdd != which) return@LaunchedEffect
            // The row pressed has gone; the list settles a frame or two later.
            for (i in 0 until 4) {
                withFrameNanos { }
                if (runCatching { focus.requestFocus() }.isSuccess) break
            }
            state.focusAdd = null
        }
        val full = list.size >= LanguagePrefs.MAX
        val open = state.adding == which
        val toggle = { if (!full) state.adding = if (open) null else which }
        ListItem(
            selected = open, onClick = toggle, colors = colors, modifier = Modifier.focusRequester(focus).tap(toggle).testTag("settings.languages.$key.add"),
            headlineContent = { Text(if (which == LanguageList.Audio) "Add an audio language" else "Add a subtitle language") },
            supportingContent = { Text(if (full) "${LanguagePrefs.MAX} is the most. Remove one to add another." else if (list.isEmpty()) "None yet" else "Up to ${LanguagePrefs.MAX}, in order") },
        )
    }
    if (state.adding == which && list.size < LanguagePrefs.MAX) {
        LanguageEdit.available(list).forEach { (code, name) ->
            item(key = "languages-$key-pick-$code") {
                val pick = { state.edit(which, LanguageEdit.add(list, code)); state.adding = null; state.focusAdd = which }
                ListItem(
                    selected = false, onClick = pick, colors = colors, modifier = Modifier.padding(start = 24.dp).tap(pick).testTag("settings.languages.$key.pick.$code"),
                    headlineContent = { Text(name) },
                )
            }
        }
    }
}

/** One chosen language: its place and name, then Move up, Move down and Remove (each focusable, each a tap target). */
@Composable
private fun LanguageRow(place: Int, name: String, first: Boolean, last: Boolean, onMove: (Int) -> Unit, onRemove: () -> Unit) {
    val brand = LocalBrand.current
    val buttonColors = ButtonDefaults.colors(
        containerColor = brand.surface.copy(alpha = 0.85f), contentColor = brand.text,
        focusedContainerColor = brand.focus, focusedContentColor = brand.background,
        disabledContainerColor = brand.surface.copy(alpha = 0.3f), disabledContentColor = brand.textMuted,
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("$place. $name", style = MaterialTheme.typography.bodyLarge, color = brand.text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onMove(-1) }, enabled = !first, colors = buttonColors, modifier = Modifier.tap { if (!first) onMove(-1) }) { Text("Move up") }
            Button(onClick = { onMove(1) }, enabled = !last, colors = buttonColors, modifier = Modifier.tap { if (!last) onMove(1) }) { Text("Move down") }
            Button(onClick = onRemove, colors = buttonColors, modifier = Modifier.tap(onRemove)) { Text("Remove") }
        }
    }
}

/** Settings › Playback: live delay and night mode, this device's. */
fun LazyListScope.playbackSettings(prefs: PlayerPrefs, colors: ListItemColors) {
    item(key = "playback-header") { SectionHeader("Playback") }
    item(key = "playback-live-delay") { SectionHeader("Live delay", small = true) }
    item(key = "playback-live-delay-note") {
        Text(
            "Play live channels at the live edge, or a little behind it so a weak connection has room to catch up.",
            style = MaterialTheme.typography.bodySmall, color = LocalBrand.current.textMuted,
        )
    }
    PlayerPrefs.LIVE_DELAYS.forEach { s ->
        item(key = "playback-live-delay-$s") {
            val choose = { prefs.chooseLiveDelay(s) }
            ListItem(
                selected = prefs.liveDelaySeconds == s, onClick = choose, colors = colors, modifier = Modifier.tap(choose).testTag("settings.live-delay.$s"),
                headlineContent = { Text(if (s == 0) "${PlayerPrefs.liveDelayLabel(s)} (default)" else PlayerPrefs.liveDelayLabel(s)) },
                trailingContent = { RadioButton(selected = prefs.liveDelaySeconds == s, onClick = null) },
            )
        }
    }
    item(key = "playback-night") {
        val toggle = { prefs.chooseNightMode(!prefs.nightMode) }
        ListItem(
            selected = false, onClick = toggle, colors = colors, modifier = Modifier.tap(toggle).testTag("settings.night-mode"),
            headlineContent = { Text("Night mode") },
            supportingContent = { Text("Quiet voices come up and loud scenes come down, for late-night watching.") },
            trailingContent = { Switch(checked = prefs.nightMode, onCheckedChange = null) },
        )
    }
}

@Composable
private fun SectionHeader(text: String, small: Boolean = false) {
    Text(
        text, style = if (small) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium, color = LocalBrand.current.textMuted,
        modifier = Modifier.padding(top = if (small) 4.dp else 12.dp, bottom = 4.dp),
    )
}
