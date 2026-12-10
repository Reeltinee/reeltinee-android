package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.SubtitleResult
import io.github.reeltinee.app.playback.SubtitleSearchText
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.tap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * "Search for subtitles…": a language (the account's subtitle language to start with), what the
 * server's subtitle providers offer for this title, and Download, which has the server keep the
 * chosen one with the title. After a download, [onRestart] plays again from here for that language.
 */
@Composable
internal fun SubtitleSearchDialog(
    client: ReeltineeClient,
    ref: String,
    onDismiss: () -> Unit,
    onRestart: (language: String) -> Unit,
    onError: (Throwable) -> Unit,
) {
    // Signed out: the app goes to sign-in, and the dialog goes with the player.
    val signedOut = { e: Throwable -> onDismiss(); onError(e) }
    val brand = LocalBrand.current
    val scope = rememberCoroutineScope()
    var languages by remember { mutableStateOf(SubtitleSearchText.languages(SubtitleSearchText.defaultLanguage(null))) }
    var chosen by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<SubtitleResult>?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var downloaded by remember { mutableStateOf(setOf<String>()) }
    var generation by remember { mutableIntStateOf(0) }
    val first = remember { FocusRequester() }
    var downloadedLanguage by remember { mutableStateOf<String?>(null) }
    val language = languages[chosen.coerceIn(0, languages.lastIndex)]

    fun search(code: String) {
        val mine = ++generation
        busy = true
        results = null
        status = "Searching…"
        scope.launch {
            try {
                val found = client.searchSubtitles(ref, code)
                if (mine != generation) return@launch
                results = found
                status = if (found.isEmpty()) SubtitleSearchText.NO_RESULTS else "${found.size} ${if (found.size == 1) "subtitle" else "subtitles"} found."
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (mine == generation) SubtitleSearchText.failureOrSignOut(e, download = false, signedOut)?.let { status = it }
            } finally {
                if (mine == generation) busy = false
            }
        }
    }

    fun download(r: SubtitleResult) {
        val searched = language
        downloading = r.id
        status = "Downloading ${r.name}…"
        scope.launch {
            try {
                client.downloadSubtitle(ref, r.id)
                downloaded = downloaded + r.id
                downloadedLanguage = searched
                status = "Downloaded ${r.name}. Your server keeps it with this title."
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                SubtitleSearchText.failureOrSignOut(e, download = true, signedOut)?.let { status = it }
            } finally {
                downloading = null
            }
        }
    }

    // The account's language first (the preference may be unset or unreachable: then the device's), and search at once.
    LaunchedEffect(ref) {
        val account = try { client.preferences().subtitleLanguage } catch (e: Exception) { if (e is CancellationException) throw e; null }
        val first = SubtitleSearchText.defaultLanguage(account)
        languages = SubtitleSearchText.languages(first)
        chosen = 0
        search(languages[0])
    }

    ChoiceDialog("Search for subtitles", onDismiss) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            // One button steps through the languages: nothing to type, a D-pad or a tap does it.
            ChoiceButton("Language: ${SubtitleSearchText.languageName(language)}", first) {
                if (!busy) { chosen = (chosen + 1) % languages.size; search(languages[chosen]) }
            }
            ChoiceButton("Search again") { if (!busy) search(language) }
        }
        if (status.isNotEmpty()) Text(status, color = brand.text, style = MaterialTheme.typography.bodyMedium)
        results?.takeIf { it.isNotEmpty() }?.let { list ->
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list.distinctBy { it.id }, key = { it.id }) { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name, color = brand.text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                            val line = listOfNotNull(if (r.hashMatch) "Hash match" else null, SubtitleSearchText.detail(r).ifEmpty { null }).joinToString(" · ")
                            if (line.isNotEmpty()) Text(line, color = brand.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                        val done = r.id in downloaded
                        val go = { if (downloading == null && !done) download(r) }
                        Button(onClick = go, modifier = Modifier.tap(go)) { Text(if (done) "Downloaded" else if (downloading == r.id) "Downloading…" else "Download") }
                    }
                }
            }
        }
        downloadedLanguage?.let { l -> ChoiceButton("Restart with these subtitles") { onRestart(l) } }
        ChoiceButton("Close", onClick = onDismiss)
    }
}
