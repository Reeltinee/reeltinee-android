package io.github.reeltinee.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemColors
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.tap
import kotlinx.coroutines.launch

/** A category picked up with Move on a TV: where it sits while Up and Down move it, not yet saved. */
private data class Pick(val id: String, val preview: List<Category>)

/**
 * The guide categories editor (Settings › Guide categories, and the guide's Edit categories):
 * every channel category in the person's order, each with a Show switch and moves, and Reset to
 * default. Each change is saved as it's made. On a TV, Select toggles Show; Move picks a category
 * up (Up and Down move it, Select puts it down, Back cancels) and Top sends it first. Focus starts
 * on the first category, not the filter above the list.
 */
@Composable
fun GuideCategoriesScreen() {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val phone = LocalPhone.current
    val editor = LocalGuideCategories.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(editor) { editor.load() }
    var query by rememberSaveable { mutableStateOf("") }
    var pick by remember { mutableStateOf<Pick?>(null) }
    // A list from the server (Reset's answer) ends a pick made on the one before.
    LaunchedEffect(editor.list) { pick = null }
    BackHandler(enabled = pick != null) { pick = null }
    val list = pick?.preview ?: editor.list
    val filtering = (list?.size ?: 0) > GuideCategoryOrder.FILTER_OVER
    val shown = remember(list, query, filtering) { list?.let { if (filtering) GuideCategoryOrder.filter(it, query) else it } }
    val sources = remember(list) { list?.let(GuideCategoryOrder::manySources) == true }
    val listState = rememberLazyListState()
    val firstRow = remember { FocusRequester() }
    val loaded = shown != null
    LaunchedEffect(loaded) {
        if (loaded && !phone) { withFrameNanos { }; runCatching { firstRow.requestFocus() } }
    }

    fun keepInView(id: String, rows: List<Category>) {
        val i = rows.indexOfFirst { it.id == id }
        if (i < 0) return
        val visible = listState.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull()?.index ?: 0
        val last = visible.lastOrNull()?.index ?: 0
        if (i <= first || i >= last) scope.launch { listState.scrollToItem((i - 2).coerceAtLeast(0)) }
    }

    fun movePicked(delta: Int) {
        val p = pick ?: return
        val next = GuideCategoryOrder.move(p.preview, p.id, delta, if (filtering) GuideCategoryOrder.filter(p.preview, query) else p.preview)
        pick = p.copy(preview = next)
        keepInView(p.id, if (filtering) GuideCategoryOrder.filter(next, query) else next)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = Gutter, vertical = if (phone) 12.dp else 24.dp)) {
        Text("Guide categories", style = MaterialTheme.typography.headlineSmall, color = brand.text)
        Text(
            "Choose which categories the guide lists and in what order. A hidden category's channels stay in All channels and Search.",
            style = MaterialTheme.typography.bodySmall, color = brand.textMuted,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            EditorButton("Reset to default", enabled = editor.list != null) { pick = null; editor.reset() }
            if (phone) EditorButton("Done") { nav.back() }
            list?.let { l ->
                Text(
                    "${l.count { it.hidden != true }} of ${l.size} shown in the guide",
                    style = MaterialTheme.typography.bodySmall, color = brand.textMuted, modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        editor.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.accentText, modifier = Modifier.padding(top = 8.dp)) }
        if (filtering) {
            Spacer(Modifier.height(10.dp))
            FilterField(query) { query = it }
        }
        Spacer(Modifier.height(10.dp))
        when {
            shown == null -> Centered(if (editor.error == null) "Loading…" else "")
            list.isNullOrEmpty() -> Centered("Your server has no channel categories.")
            shown.isEmpty() -> Centered("No categories match \"${query.trim()}\".")
            else -> LazyColumn(
                Modifier.fillMaxWidth(if (phone) 1f else 0.7f),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(if (phone) 12.dp else 8.dp),
                contentPadding = PaddingValues(bottom = 32.dp),
            ) {
                itemsIndexed(shown, key = { _, c -> c.id }) { i, c ->
                    val first = i == 0
                    val last = i == shown.lastIndex
                    val toggle = {
                        if (pick == null) editor.change(GuideCategoryOrder.setHidden(editor.list.orEmpty(), c.id, c.hidden != true))
                    }
                    val onMove = { delta: Int -> editor.change(GuideCategoryOrder.move(editor.list.orEmpty(), c.id, delta, shown)) }
                    val onTop = {
                        pick = null
                        editor.change(GuideCategoryOrder.toTop(editor.list.orEmpty(), c.id))
                        // On a TV, focus goes with the category to the top of the list.
                        if (!phone) scope.launch { listState.scrollToItem(0) }
                    }
                    val source = if (sources) c.source?.name else null
                    if (phone) {
                        PhoneCategoryRow(c, source, first, last, onShow = toggle, onMove = onMove, onTop = onTop)
                    } else {
                        TvCategoryRow(
                            c, source, first,
                            picked = pick?.id == c.id,
                            anyPicked = pick != null,
                            modifier = if (first) Modifier.focusRequester(firstRow) else Modifier,
                            onShow = toggle,
                            onMove = {
                                val p = pick
                                when {
                                    p == null -> editor.list?.let { pick = Pick(c.id, it) }
                                    p.id == c.id -> { pick = null; editor.change(p.preview) }
                                }
                            },
                            onPickedKey = { key ->
                                when (key) {
                                    Key.DirectionUp -> { movePicked(-1); true }
                                    Key.DirectionDown -> { movePicked(1); true }
                                    // Focus stays on the picked category until it's put down.
                                    Key.DirectionLeft, Key.DirectionRight -> true
                                    else -> false
                                }
                            },
                            onTop = onTop,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun categoryColors(): ListItemColors {
    val brand = LocalBrand.current
    return ListItemDefaults.colors(
        containerColor = brand.surface.copy(alpha = 0.5f), contentColor = brand.text,
        focusedContainerColor = brand.focus, focusedContentColor = brand.background,
        selectedContainerColor = brand.surfaceRaised, selectedContentColor = brand.text,
    )
}

@Composable
private fun EditorButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val brand = LocalBrand.current
    val colors = ButtonDefaults.colors(
        containerColor = brand.surface.copy(alpha = 0.85f), contentColor = brand.text,
        focusedContainerColor = brand.focus, focusedContentColor = brand.background,
        disabledContainerColor = brand.surface.copy(alpha = 0.3f), disabledContentColor = brand.textMuted,
    )
    Button(onClick = onClick, enabled = enabled, colors = colors, modifier = modifier.tap { if (enabled) onClick() }) { Text(text) }
}

private fun status(c: Category, source: String?): String =
    listOfNotNull(if (c.hidden == true) "Hidden" else "Shown", source).joinToString("  ·  ")

/** A phone's row: the name with a Show switch (a tap toggles it), and Move up, Move down and Top below. */
@Composable
private fun PhoneCategoryRow(
    c: Category, source: String?, first: Boolean, last: Boolean,
    onShow: () -> Unit, onMove: (Int) -> Unit, onTop: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ListItem(
            selected = false, onClick = onShow, colors = categoryColors(), modifier = Modifier.tap(onShow),
            headlineContent = { Text(c.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            supportingContent = { Text(status(c, source)) },
            trailingContent = { Switch(checked = c.hidden != true, onCheckedChange = null) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditorButton("Move up", enabled = !first) { onMove(-1) }
            EditorButton("Move down", enabled = !last) { onMove(1) }
            EditorButton("Move to top", enabled = !first) { onTop() }
        }
    }
}

/**
 * A TV's row: the name with a Show switch (Select toggles it), then Move and Top. Picked up, the
 * row is outlined and says how to move it; Up and Down move it and Select on Move puts it down.
 */
@Composable
private fun TvCategoryRow(
    c: Category, source: String?, first: Boolean, picked: Boolean, anyPicked: Boolean, modifier: Modifier,
    onShow: () -> Unit, onMove: () -> Unit, onPickedKey: (Key) -> Boolean, onTop: () -> Unit,
) {
    val brand = LocalBrand.current
    val shape = RoundedCornerShape(10.dp)
    val outline = if (picked) Modifier.border(BorderStroke(3.dp, brand.accentText), shape).background(brand.surfaceRaised, shape) else Modifier
    Row(
        Modifier.fillMaxWidth().clip(shape).then(outline).padding(if (picked) 6.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ListItem(
            selected = picked, onClick = onShow, colors = categoryColors(), modifier = modifier.weight(1f),
            // While one category is picked up, the others can't be focused into: Up and Down move it.
            enabled = !anyPicked || picked,
            headlineContent = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = {
                Text(if (picked) "Moving: Up and Down move it, Select puts it down, Back cancels" else status(c, source), maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailingContent = { Switch(checked = c.hidden != true, onCheckedChange = null) },
        )
        EditorButton(
            if (picked) "Put down" else "Move",
            enabled = !anyPicked || picked,
            modifier = Modifier.onPreviewKeyEvent { e -> picked && e.type == KeyEventType.KeyDown && onPickedKey(e.key) },
        ) { onMove() }
        // Enabled on the first row too (a press does nothing): a button that turns off under focus drops it.
        EditorButton("Top", enabled = !anyPicked) { if (!first) onTop() }
    }
}

/** The filter above a long list. Reached by moving up from the first category; it never takes focus on its own. */
@Composable
private fun FilterField(query: String, onChange: (String) -> Unit) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium.copy(color = brand.text),
        cursorBrush = SolidColor(brand.accentText),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(if (LocalPhone.current) 1f else 0.5f).onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Row(
                Modifier.clip(RoundedCornerShape(24.dp)).background(brand.surface)
                    .border(BorderStroke(if (focused) 3.dp else 1.dp, if (focused) brand.focus else brand.surfaceRaised), RoundedCornerShape(24.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = brand.textMuted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box {
                    if (query.isEmpty()) Text("Filter categories", style = MaterialTheme.typography.titleMedium, color = brand.textMuted)
                    inner()
                }
            }
        },
    )
}
