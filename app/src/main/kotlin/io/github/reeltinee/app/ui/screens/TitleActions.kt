package io.github.reeltinee.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.KeepState
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.load
import kotlinx.coroutines.launch
import java.net.URI

/** Open only a canonical watch link, never an arbitrary URI from a source. */
internal fun trailerUrl(url: String?): String? {
    val uri = url?.let { runCatching { URI(it) }.getOrNull() } ?: return null
    val host = uri.host?.lowercase() ?: return null
    if (uri.scheme != "https" || (host != "youtube.com" && !host.endsWith(".youtube.com"))) return null
    val id = uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }?.drop(2) ?: return null
    if (!Regex("[a-zA-Z0-9_-]{11}").matches(id)) return null
    return "https://www.youtube.com/watch?v=$id"
}

@Composable
internal fun KeepDialog(ref: String, close: () -> Unit) {
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val scope = rememberCoroutineScope()
    var status by remember(ref) { mutableStateOf<KeepState?>(null) }
    var failure by remember(ref) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    suspend fun update(request: Boolean) {
        if (busy) return
        busy = true
        failure = null
        nav.load { if (request) client.requestKeep(ref) else client.keepStatus(ref) }
            .onSuccess { status = it }
            .onFailure {
                failure = when ((it as? ClientError.Server)?.code) {
                    "keep_quota" -> "You've reached your request limit for now."
                    "keep_no_account" -> "Requests aren't set up for your account yet."
                    else -> "Couldn't check this request. Try again."
                }
            }
        busy = false
    }
    LaunchedEffect(ref) { update(false) }
    ChoiceDialog("Keep in the library", onDismiss = close) {
        val message = failure ?: when (status?.state) {
            null -> "Checking…"
            "none" -> "This title plays from a stream. Ask to keep a copy in the library."
            "partial" -> "Some of this show is already in the library."
            "requested" -> "Requested. It'll be in the library once it's ready."
            "waiting" -> "Requested. Waiting for release."
            "available" -> "Already in the library."
            else -> "This title can't be requested."
        }
        Text(message, color = LocalBrand.current.text)
        val first = remember { FocusRequester() }
        val action = when {
            busy -> null
            failure != null -> "Try again"
            status?.state == "none" -> "Keep in the library"
            status?.state == "partial" -> "Keep the rest"
            else -> null
        }
        if (action != null) {
            ChoiceButton(action, first) { scope.launch { update(request = failure == null) } }
        }
        ChoiceButton("Close", first.takeIf { action == null }, onClick = close)
    }
}
