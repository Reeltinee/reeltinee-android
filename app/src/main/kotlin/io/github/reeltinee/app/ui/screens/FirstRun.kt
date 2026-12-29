package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.Checkbox
import androidx.tv.material3.CheckboxDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.RadioButton
import androidx.tv.material3.RadioButtonDefaults
import androidx.tv.material3.Text
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.requestWhenReady
import io.github.reeltinee.app.ui.tap
import io.github.reeltinee.app.ui.screens.FirstRunState.Step
import kotlinx.coroutines.launch

/** Home's notice for a person whose media server library isn't linked yet. Not focusable: it only tells. */
@Composable
internal fun LibraryNotice(notice: FirstRunModel.Notice, modifier: Modifier = Modifier) {
    val brand = LocalBrand.current
    Column(
        modifier.fillMaxWidth().testTag("home.notice")
            .background(brand.surface.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(notice.title, style = MaterialTheme.typography.titleSmall, color = brand.text)
        Spacer(Modifier.padding(top = 4.dp))
        Text(notice.body, style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
    }
}

/**
 * The first run, over Home: pick favorite channels, then a subtitle language, then done. On a TV
 * the step's text and buttons sit on the left and its list on the right, so Left and Right move
 * between them and every channel is a D-pad press away; on a phone the list sits between the text
 * and the buttons. The system Back goes back a step (on the first, it skips). [onClosed] runs once
 * it is saved or skipped.
 */
@Composable
internal fun FirstRunDialog(state: FirstRunState, onClosed: () -> Unit) {
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(state) { state.load() }
    LaunchedEffect(state.closed) { if (state.closed) onClosed() }
    val colors = ListItemDefaults.colors(
        containerColor = brand.surface, contentColor = brand.text,
        focusedContainerColor = brand.focus, focusedContentColor = brand.background,
        selectedContainerColor = brand.surfaceRaised, selectedContentColor = brand.text,
    )
    fun launch(work: suspend () -> Unit) { scope.launch { work() } }

    Dialog(
        onDismissRequest = { launch { state.back() } },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        // Request focus in the dialog's own composition. A request from Home can succeed
        // on Next while the dialog still has its loading layout, before the first row exists.
        val ready = state.step != Step.Channels || state.channels != null || state.loadFailed
        val start = remember(state.step, ready) { FocusRequester() }
        if (!phone && ready) {
            LaunchedEffect(start) { start.requestWhenReady() }
        }
        val shell = Modifier.fillMaxWidth(if (phone) 0.92f else 0.72f).heightIn(max = if (phone) 640.dp else 480.dp)
            .background(brand.background, RoundedCornerShape(20.dp)).padding(24.dp)
        val status: @Composable ColumnScope.() -> Unit = {
            state.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.accentText) }
        }
        when (state.step) {
            Step.Channels -> {
                val list = state.channels
                Steps(
                    shell, phone, "Welcome to Reeltinee",
                    "Pick the channels you watch most. Find them in Saved and at the top of Channels in Live TV.",
                    status = {
                        Text(FirstRunModel.pickedText(state.picked.size), style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
                        status()
                    },
                    actions = {
                        val toFocus = if (list.isNullOrEmpty()) Modifier.focusRequester(start) else Modifier
                        Button(onClick = { state.next() }, modifier = toFocus.tap { state.next() }) { Text("Next") }
                        OutlinedButton(onClick = { launch { state.skip() } }, enabled = !state.busy, modifier = Modifier.tap { launch { state.skip() } }) {
                            Text("Skip setup")
                        }
                    },
                ) { m ->
                    when {
                        state.loadFailed -> Text(FirstRunModel.CHANNELS_FAILED, m, style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
                        list == null -> Text("Loading channels…", m, style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
                        else -> LazyColumn(m, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            itemsIndexed(list, key = { _, c -> c.ref }) { i, c ->
                                val on = c.ref in state.picked
                                val toggle = { state.toggle(c.ref) }
                                ListItem(
                                    selected = on, onClick = toggle, colors = colors,
                                    modifier = Modifier.tap(toggle).then(if (i == 0) Modifier.focusRequester(start) else Modifier),
                                    leadingContent = c.numberText?.let { n -> { Text(n, modifier = Modifier.width(44.dp), maxLines = 1) } },
                                    headlineContent = { Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    trailingContent = {
                                        val ink = LocalContentColor.current
                                        Checkbox(
                                            checked = on, onCheckedChange = null,
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = ink, uncheckedColor = ink,
                                                checkmarkColor = if (ink == brand.background) brand.focus else brand.background,
                                            ),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
            Step.Subtitles -> {
                val choices = listOf("" to "Off") + FirstRunModel.languagesWith(state.subtitleLanguage)
                val chosen = choices.indexOfFirst { it.first == state.subtitleLanguage }.coerceAtLeast(0)
                Steps(
                    shell, phone, "Subtitles",
                    "Turn subtitles on in a language, or leave them off. You can change this any time on the web, in Settings.",
                    status = status,
                    actions = {
                        Button(onClick = { state.next() }, modifier = Modifier.tap { state.next() }) { Text("Next") }
                        if (!state.channels.isNullOrEmpty()) {
                            OutlinedButton(onClick = { launch { state.back() } }, modifier = Modifier.tap { launch { state.back() } }) { Text("Back") }
                        }
                    },
                ) { m ->
                    LazyColumn(m, state = rememberLazyListState(initialFirstVisibleItemIndex = chosen), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(choices, key = { _, l -> "lang-" + l.first }) { i, (code, name) ->
                            val pick = { state.subtitleLanguage = code }
                            ListItem(
                                selected = code == state.subtitleLanguage, onClick = pick, colors = colors,
                                modifier = Modifier.tap(pick).then(if (i == chosen) Modifier.focusRequester(start) else Modifier),
                                headlineContent = { Text(name) },
                                trailingContent = { SelectionMark(code == state.subtitleLanguage) },
                            )
                        }
                    }
                }
            }
            Step.Done -> Steps(
                shell, phone, "You're all set", FirstRunModel.doneText(state.picked.size),
                status = status,
                actions = {
                    Button(onClick = { launch { state.finish() } }, enabled = !state.busy, modifier = Modifier.focusRequester(start).tap { launch { state.finish() } }) {
                        Text(if (state.busy) "Saving…" else "Start watching")
                    }
                    OutlinedButton(onClick = { launch { state.back() } }, enabled = !state.busy, modifier = Modifier.tap { launch { state.back() } }) { Text("Back") }
                },
                list = null,
            )
        }
    }
}

/** Match the row's ink on both a dark background and the TV's cream focus fill. */
@Composable
internal fun SelectionMark(selected: Boolean) {
    val ink = LocalContentColor.current
    RadioButton(
        selected = selected, onClick = null,
        colors = RadioButtonDefaults.colors(selectedColor = ink, unselectedColor = ink),
    )
}

/**
 * One step's layout. TV: the title, text, status and buttons in a column on the left, [list] on
 * the right. Phone: one column, the list between the text and the buttons.
 */
@Composable
private fun Steps(
    modifier: Modifier,
    phone: Boolean,
    title: String,
    body: String,
    status: @Composable ColumnScope.() -> Unit,
    actions: @Composable () -> Unit,
    list: (@Composable (Modifier) -> Unit)?,
) {
    val brand = LocalBrand.current
    val text: @Composable ColumnScope.() -> Unit = {
        Text(title, color = brand.text, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(body, color = brand.textMuted, style = MaterialTheme.typography.bodyMedium)
    }
    if (phone || list == null) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            text()
            list?.invoke(Modifier.weight(1f, fill = false))
            status()
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(0.42f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                text()
                status()
                Spacer(Modifier.padding(top = 4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
            }
            Column(Modifier.weight(0.58f)) { list(Modifier.fillMaxWidth()) }
        }
    }
}
