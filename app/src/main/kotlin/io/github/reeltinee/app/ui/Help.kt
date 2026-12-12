package io.github.reeltinee.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.ui.screens.qr

/**
 * The help pages on the project's website: one short page per question, with each device's
 * steps. Settings, Help opens them in the browser on a phone; a TV may have no browser, so it
 * shows a QR code to open them on a phone instead.
 */
object Help {
    const val URL = "https://reeltinee.app/help/"
    /** How the address reads on screen, for someone typing it by hand. */
    const val SHOWN = "reeltinee.app/help"

    /** Opens the help pages in the browser; false when nothing on the device can open a web page. */
    fun open(context: Context): Boolean =
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(URL))) }.isSuccess
}

/** Help on a TV: a QR code that opens the help pages on a phone, and Close. */
@Composable
internal fun HelpQrDialog(onDismiss: () -> Unit) {
    val brand = LocalBrand.current
    val close = remember { FocusRequester() }
    val code = remember { qr(Help.URL, 512) }
    ChoiceDialog("Help on your phone", onDismiss) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp).testTag("help.qr")) {
                Image(code.asImageBitmap(), contentDescription = "A QR code that opens Reeltinee's help pages on your phone", filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Scan the code with your phone's camera to open Reeltinee's help pages: short answers about signing in, live TV, picture and sound, kids profiles and privacy.",
                    style = MaterialTheme.typography.bodyMedium, color = brand.text,
                )
                Text("Or go to ${Help.SHOWN} on any phone or computer.", style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
            }
        }
        ChoiceButton("Close", focus = close, onClick = onDismiss)
    }
}
