package io.github.reeltinee.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import io.github.reeltinee.app.PairLink
import io.github.reeltinee.app.Phase
import io.github.reeltinee.app.Session
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.sameServer
import java.io.IOException

internal sealed interface ApprovalStep {
    data object Lookup : ApprovalStep
    data class Confirm(val device: String) : ApprovalStep
    data class Approve(val device: String) : ApprovalStep
    data class Success(val device: String) : ApprovalStep
    data class Error(val message: String, val retry: ApprovalStep? = null) : ApprovalStep
}

/**
 * Whether a TV sign-in to approve waits: while "Who's watching?" ([picker]) or a people step
 * ([step]: a PIN, the panel) is up, the person may not have been let in, so approving now could sign the TV
 * in as them without their PIN. The link stays pending and shows once they're in.
 */
internal fun approvalWaits(phase: Phase, picker: String?, step: Any?): Boolean =
    phase == Phase.SignedIn && (picker != null || step != null)

@Composable
internal fun PairApprovalDialog(session: Session, link: PairLink) {
    val dismiss = { session.pendingPair = null }
    val title = "Approve sign-in on a TV"
    if (session.phase != Phase.SignedIn || !sameServer(link.server, session.server)) {
        val context = LocalContext.current
        val uri = remember(link) { Uri.parse(link.server) }
        var browserUnavailable by remember { mutableStateOf(false) }
        PairAlertDialog(
            title = title,
            message = if (browserUnavailable) "Couldn't open a browser on this device." else
                "This app isn't signed in to ${uri.host}${if (uri.port != -1) ":${uri.port}" else ""}. You can approve the TV in your browser instead.",
            onDismiss = dismiss,
            confirmLabel = if (browserUnavailable) "OK" else "Approve in browser",
            onConfirm = {
                if (browserUnavailable) {
                    dismiss()
                } else {
                    val url = uri.buildUpon().appendPath("pair").appendQueryParameter("code", link.code).build()
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, url))
                        dismiss()
                    } catch (_: ActivityNotFoundException) {
                        browserUnavailable = true
                    }
                }
            },
            dismissLabel = if (browserUnavailable) null else "Cancel",
        )
        return
    }

    val client = session.client
    var step by remember(client) { mutableStateOf<ApprovalStep>(ApprovalStep.Lookup) }
    val current = step
    LaunchedEffect(client, current) {
        try {
            when (current) {
                ApprovalStep.Lookup -> {
                    val device = client.pairLookup(link.code).deviceName.trim().ifEmpty { "this TV" }
                    step = ApprovalStep.Confirm(device)
                }
                is ApprovalStep.Approve -> {
                    client.pairApprove(link.code)
                    step = ApprovalStep.Success(current.device)
                }
                else -> Unit
            }
        } catch (e: IOException) {
            // Signed out: the dialog turns to approving in the browser (this app isn't signed in).
            pairFailure(e, current) { session.lostSession() }?.let { step = it }
        }
    }

    when (current) {
        ApprovalStep.Lookup -> PairAlertDialog(title, "Checking the TV's code…", dismiss, dismissLabel = "Cancel")
        is ApprovalStep.Confirm -> PairAlertDialog(
            "Approve sign-in on ${current.device}?",
            // A QR code from anywhere but your own TV could sign a stranger's TV in.
            "${current.device} will be signed in to Reeltinee as you. Check that the TV shows ${link.code}.",
            dismiss,
            confirmLabel = "Approve",
            onConfirm = { step = ApprovalStep.Approve(current.device) },
            dismissLabel = "Not now",
        )
        is ApprovalStep.Approve -> PairAlertDialog(title, "Approving sign-in…", onDismiss = {})
        is ApprovalStep.Success -> PairAlertDialog("${current.device} is signing in.", null, dismiss, "OK", dismiss)
        is ApprovalStep.Error -> PairAlertDialog(
            title, current.message, dismiss,
            confirmLabel = if (current.retry != null) "Try again" else "OK",
            onConfirm = { current.retry?.let { step = it } ?: dismiss() },
            dismissLabel = if (current.retry != null) "Cancel" else null,
        )
    }
}

@Composable
private fun PairAlertDialog(
    title: String,
    message: String?,
    onDismiss: () -> Unit,
    confirmLabel: String? = null,
    onConfirm: () -> Unit = {},
    dismissLabel: String? = null,
) {
    val brand = LocalBrand.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().background(brand.surface, RoundedCornerShape(24.dp)).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, color = brand.text, style = MaterialTheme.typography.titleLarge)
            if (message != null) Text(message, color = brand.textMuted, style = MaterialTheme.typography.bodyMedium)
            if (confirmLabel != null || dismissLabel != null) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (dismissLabel != null) {
                        OutlinedButton(onClick = onDismiss, modifier = Modifier.tap(onDismiss)) { Text(dismissLabel) }
                    }
                    if (confirmLabel != null) {
                        Button(onClick = onConfirm, modifier = Modifier.tap(onConfirm)) { Text(confirmLabel) }
                    }
                }
            }
        }
    }
}

/**
 * The step after a failed lookup or approval of [retry]; null for "signed out", which goes to
 * [onSignedOut] instead so the app signs out as it does after any other call.
 */
internal fun pairFailure(e: IOException, retry: ApprovalStep, onSignedOut: () -> Unit): ApprovalStep? {
    if (e is ClientError.SignedOut) {
        onSignedOut()
        return null
    }
    val error = e as? ClientError.Server
    return when {
        error?.status == 404 && error.code == "pairing_not_found" -> ApprovalStep.Error(
            "That TV isn't waiting with this code anymore. Open sign-in on the TV again and scan the new code.",
        )
        error?.status == 410 && error.code == "pairing_expired" ->
            ApprovalStep.Error(error.message.orEmpty())
        else -> ApprovalStep.Error("Couldn't complete TV sign-in. Try again.", retry = retry)
    }
}
