package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceButtonRow
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.HighlightedTitle
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.load
import java.time.Instant
import java.time.ZoneId

/** Use local midnights, including on the two days when the clock changes. */
internal fun scheduleDay(now: Instant, offset: Int, zone: ZoneId): Pair<Instant, Instant> {
    val day = now.atZone(zone).toLocalDate().plusDays(offset.toLong())
    return day.atStartOfDay(zone).toInstant() to day.plusDays(1).atStartOfDay(zone).toInstant()
}

/** A day of the same guide, opened from a channel's hold menu without changing the tune. */
@Composable
internal fun ChannelSchedule(channel: Channel, lineup: ChannelLineup, dismiss: () -> Unit, watch: () -> Unit) {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val now = remember { Instant.now() }
    val zone = remember { ZoneId.systemDefault() }
    var offset by remember { mutableIntStateOf(0) }
    var attempts by remember { mutableIntStateOf(0) }
    val (from, to) = remember(offset) { scheduleDay(now, offset, zone) }
    var programs by remember(from, attempts) { mutableStateOf<List<Programme>?>(null) }
    var error by remember(from, attempts) { mutableStateOf<String?>(null) }
    val category = lineup.category.takeUnless { personalGuideGroup(it) || it == LiveTv.YOURS }
    LaunchedEffect(channel.ref, from, attempts) {
        nav.load {
            GuidePaging.personal(listOf(channel.ref)) { cursor ->
                client.guide(from, to, category, cursor, GuidePaging.PAGE)
            }
        }.onSuccess {
            programs = GuideWindow.overlapping(it.firstOrNull()?.programmes.orEmpty(), from, to)
        }.onFailure { error = it.message ?: "Couldn't load the channel schedule." }
    }

    val first = remember { FocusRequester() }
    ChoiceDialog("Channel schedule", dismiss) {
        Text("${channel.title}  ·  ${GuideWindow.dayName(from, now, zone)}", fontWeight = FontWeight.Bold, color = brand.text)
        ChoiceButtonRow {
            ChoiceButton("Close", first, dismiss)
            if (offset > -1) ChoiceButton("Earlier") { offset-- }
            if (offset < 1) ChoiceButton("Later") { offset++ }
        }
        val items = programs
        when {
            error != null -> {
                Text(error.orEmpty(), color = brand.text)
                ChoiceButton("Retry") { attempts++ }
            }
            items == null -> Text("Loading the schedule", color = brand.textMuted)
            items.isEmpty() -> Text("No program information", color = brand.textMuted)
            else -> for (program in items) {
                val time = Format.span(program.startAt, program.stopAt)
                when {
                    program.onAt(now) -> ChoiceButton("Watch live  ·  $time\n${program.title}") { dismiss(); watch() }
                    program.replayable(now) -> ChoiceButton("Start over  ·  $time\n${program.title}") {
                        dismiss()
                        nav.open(Route.Player(Play.Catchup(channel, program, lineup)))
                    }
                    else -> {
                        var focused by remember(program.start) { mutableStateOf(false) }
                        Column(
                            Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                                .background(if (focused) brand.surfaceRaised else Color.Transparent, RoundedCornerShape(8.dp))
                                .semantics(mergeDescendants = true) { }.focusable().padding(8.dp),
                        ) {
                            Text(time, color = brand.textMuted, fontSize = 14.sp)
                            HighlightedTitle(program.title, brand.text, focused, 16.sp)
                        }
                    }
                }
            }
        }
    }
}
