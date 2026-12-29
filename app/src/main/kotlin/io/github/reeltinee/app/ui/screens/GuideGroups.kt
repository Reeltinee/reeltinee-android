package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.HighlightedTitle
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalCovered
import io.github.reeltinee.app.ui.tileClickable
import kotlinx.coroutines.delay

internal fun personalGuideGroup(id: String?) = id == LiveTv.RECENT || id == LiveTv.FAVORITES

/** Only filters have a category. All channels uses the server's null category. */
internal data class GuideGroup(val label: String, val category: String? = null, val action: Boolean = false) {
    val key get() = if (action) "action.$label" else category ?: "all"
}

internal fun guideGroups(categories: List<Category>, sports: Boolean, recordings: Boolean, editable: Boolean) = buildList {
    add(GuideGroup("Recently watched", LiveTv.RECENT))
    add(GuideGroup("Saved", LiveTv.FAVORITES))
    add(GuideGroup("All channels"))
    if (sports) add(GuideGroup("Sports", action = true))
    if (recordings) add(GuideGroup("Recordings", action = true))
    if (editable) add(GuideGroup("Edit categories", action = true))
    categories.distinctBy { it.id }.forEach { add(GuideGroup(it.name, it.id)) }
}

/** Rows stay in place while focus crosses the column. Only a pause or an explicit choice changes them. */
@Composable
internal fun TvGuideGroups(
    categories: List<Category>,
    category: String?,
    groupFocus: FocusRequester,
    editFocus: FocusRequester,
    sports: Boolean,
    recordings: Boolean,
    editable: Boolean,
    onOpen: (String) -> Unit,
    onFilter: (String?, Boolean) -> Unit,
) {
    val brand = LocalBrand.current
    val groups = remember(categories, sports, recordings, editable) {
        guideGroups(categories, sports, recordings, editable)
    }
    val state = rememberLazyListState()
    var resting by remember { mutableStateOf<GuideGroup?>(null) }
    val covered = LocalCovered.current
    LaunchedEffect(resting, covered, category) {
        val entry = resting ?: return@LaunchedEffect
        if (covered || entry.action || entry.category == category) return@LaunchedEffect
        delay(CATEGORY_REST_MS)
        onFilter(entry.category, false)
    }
    LazyColumn(
        modifier = Modifier.padding(start = Gutter).width(168.dp).fillMaxHeight().testTag("guide.categories"),
        state = state,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items(groups, key = { if (it.action) it.key else "filter.${it.category ?: "\u0000"}" }) { entry ->
            val active = !entry.action && entry.category == category
            val focused = resting == entry
            val shape = RoundedCornerShape(8.dp)
            Box(
                Modifier.fillMaxWidth().heightIn(min = 38.dp).clip(shape)
                    // Left from the time bar targets the selected filter, even on the first visit.
                    .then(if (active) Modifier.background(brand.surfaceRaised).focusRequester(groupFocus) else Modifier)
                    .then(if (focused) Modifier.border(2.dp, brand.focus, shape) else Modifier)
                    .then(if (entry.action && entry.label == "Edit categories") Modifier.focusRequester(editFocus) else Modifier)
                    .testTag("guide.category.${entry.key}")
                    .semantics { if (!entry.action) selected = active }
                    .onFocusChanged {
                        if (it.isFocused) resting = entry else if (resting == entry) resting = null
                    }
                    .onPreviewKeyEvent {
                        if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionRight) {
                            onFilter(if (entry.action) category else entry.category, true)
                            true
                        } else false
                    }
                    .tileClickable(phone = false, onClick = {
                        if (entry.action) onOpen(entry.label) else onFilter(entry.category, true)
                    })
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                HighlightedTitle(entry.label, brand.text, focused && !state.isScrollInProgress, 14.sp)
            }
        }
    }
}
