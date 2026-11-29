package io.github.reeltinee.app.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.PosterCard
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.load
import kotlinx.coroutines.delay

/** Search films and shows; the TV's own keyboard (and its voice button) types. */
@Composable
fun SearchScreen() {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    var text by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var note by remember { mutableStateOf<String?>("Find a film or show by its title.") }
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(text) {
        if (text.isBlank()) { results = emptyList(); note = "Find a film or show by its title."; return@LaunchedEffect }
        delay(400)
        nav.load { client.search(text.trim()) }
            .onSuccess { results = it; note = if (it.isEmpty()) "Nothing called \"${text.trim()}\"." else null }
            .onFailure { note = it.message }
    }

    Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge.copy(color = brand.text),
            cursorBrush = SolidColor(brand.accentText),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.padding(horizontal = Gutter).fillMaxWidth(0.6f).onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Row(
                    Modifier.clip(RoundedCornerShape(28.dp)).background(brand.surface)
                        .border(BorderStroke(if (focused) 3.dp else 1.dp, if (focused) brand.focus else brand.surfaceRaised), RoundedCornerShape(28.dp))
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = brand.textMuted, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Box {
                        if (text.isEmpty()) Text("Films and shows", style = MaterialTheme.typography.titleLarge, color = brand.textMuted)
                        inner()
                    }
                }
            },
        )
        note?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = brand.textMuted, modifier = Modifier.padding(horizontal = Gutter, vertical = 20.dp)) }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(132.dp),
            contentPadding = PaddingValues(horizontal = Gutter, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.fillMaxSize().focusRestorer(),
        ) {
            items(results, key = { it.ref }) { item -> PosterCard(item, onClick = { nav.open(Route.Detail(item.ref)) }, onFocus = {}) }
        }
    }
}
