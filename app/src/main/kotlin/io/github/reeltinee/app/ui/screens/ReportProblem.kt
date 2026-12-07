package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.IssueReport
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalServices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val MAX_REPORT_LENGTH = 500

@Composable
internal fun ReportProblem(ref: String, close: () -> Unit) {
    val brand = LocalBrand.current
    val client = LocalServices.current.client
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    var kind by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    val dismiss = { if (!sending) close() }

    ChoiceDialog("Report a problem", dismiss) {
        val status = result
        val selected = kind
        when {
            status != null -> {
                Text(status, color = brand.text)
                ChoiceButton("OK", first, close)
            }
            sending -> Text("Sending…", color = brand.text)
            selected == null -> {
                Text("What went wrong?", color = brand.text)
                listOf("Video", "Audio", "Subtitles", "Other").forEach { label ->
                    ChoiceButton(label, if (label == "Video") first else null) { kind = label }
                }
                ChoiceButton("Cancel", onClick = close)
            }
            else -> {
                Text(selected, color = brand.text)
                Text("Message (optional, up to $MAX_REPORT_LENGTH characters)", color = brand.text)
                val shape = RoundedCornerShape(8.dp)
                BasicTextField(
                    value = message,
                    onValueChange = { message = it.take(MAX_REPORT_LENGTH) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = brand.text),
                    cursorBrush = SolidColor(brand.focus),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Optional message" }
                        .onFocusChanged { editing = it.isFocused }
                        .border(2.dp, if (editing) brand.focus else brand.surfaceRaised, shape)
                        .background(brand.background, shape).padding(12.dp),
                    minLines = 2,
                    maxLines = 3,
                )
                ChoiceButton("Send report", first) {
                    if (!sending) {
                        sending = true
                        scope.launch {
                            result = try {
                                client.reportIssue(ref, IssueReport(selected.lowercase(), message))
                                "Thanks — reported."
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                if (e is ClientError.SignedOut) nav.onError(e)
                if (e is ClientError.Server && e.status == 403 && e.code == "no_seerr_user") {
                                    "Your account can't report problems yet."
                                } else "Couldn't send the report. Try again later."
                            } finally {
                                sending = false
                            }
                        }
                    }
                }
                ChoiceButton("Back") { kind = null }
                ChoiceButton("Cancel", onClick = close)
            }
        }
    }
}
