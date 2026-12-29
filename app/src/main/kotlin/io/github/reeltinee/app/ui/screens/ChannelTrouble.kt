package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import io.github.reeltinee.app.R
import io.github.reeltinee.app.ui.Bricolage
import io.github.reeltinee.app.ui.BricolageDisplay
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.tileClickable

internal fun channelFailureReason(message: String?): String {
    val reason = message.orEmpty().trim().trimEnd('.', '…').trimEnd()
    if (reason.isEmpty()) return "This channel is unavailable."
    val sentence = reason.replaceFirstChar { it.uppercaseChar() }
    return if (sentence.last() in "!?") sentence else "$sentence."
}

private const val PAW_X = 0.9f
private const val PAW_Y = 0.69f

/** The video slot can be the whole TV, the phone's picture, or the picture beside a channel list. */
@Composable
internal fun ChannelTrouble(
    channel: String?,
    message: String?,
    interactive: Boolean,
    retry: () -> Unit,
    close: () -> Unit,
    otherChannels: (() -> Unit)? = null,
) {
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    val first = remember { FocusRequester() }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(interactive, windowFocused, channel) {
        if (interactive && windowFocused) {
            repeat(3) {
                withFrameNanos { }
                if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            }
        }
    }
    val title = "${channel?.takeIf { it.isNotBlank() } ?: "This channel"} isn't playing"
    val reason = channelFailureReason(message)
    BoxWithConstraints(
        Modifier.fillMaxSize().background(brand.background).testTag("live.trouble")
            .then(if (interactive) Modifier else Modifier.clearAndSetSemantics { }),
    ) {
        val wide = maxWidth > maxHeight
        val small = maxHeight < 300.dp
        val plain = LocalDensity.current.fontScale >= 1.5f
        val unit = minOf(maxWidth / 1920f, maxHeight / 1080f)
        val width = if (wide) unit * 1050f else (maxWidth - 48.dp).coerceIn(1.dp, 460.dp)
        val height = width * 0.6f
        val left = (maxWidth - unit * 1760f) / 2
        val rest = (maxHeight - height) / 2 + height * PAW_Y + unit * 10f
        val buttonWidth = (width * 0.19f).coerceAtLeast(86.dp)
        val words: @Composable () -> Unit = {
            Column(
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(if (small) 4.dp else 8.dp),
            ) {
                Text(title, fontFamily = BricolageDisplay, fontWeight = FontWeight.Bold,
                    fontSize = if (small) 17.sp else 27.sp, color = brand.text,
                    modifier = Modifier.semantics { heading() })
                Text(reason, fontFamily = Bricolage, fontSize = if (small) 14.sp else 16.sp,
                    color = brand.textMuted, modifier = Modifier.testTag("live.trouble.reason"))
            }
        }
        val actions: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TroubleButton("Retry", interactive, Modifier.widthIn(min = buttonWidth).focusRequester(first).testTag("retry"), retry)
                if (otherChannels != null) {
                    TroubleButton("Other channels", interactive, Modifier.testTag("live.trouble.channels"), otherChannels)
                }
            }
        }
        val content = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        when {
            plain -> Column(
                content.padding(start = 24.dp, top = if (phone) 60.dp else 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
            ) {
                words()
                actions()
            }
            wide -> {
                // Both the picture and the actions rest on the same baseline. More lines of
                // text move them down together, and even a very long reason can scroll.
                val overhang = height * (1f - PAW_Y) - unit * 10f
                Box(content.padding(bottom = overhang), contentAlignment = Alignment.TopStart) {
                    Box(Modifier.fillMaxWidth().heightIn(min = rest), contentAlignment = Alignment.BottomStart) {
                        Cat(width, height, Modifier.offset(x = left, y = overhang))
                        Column(
                            Modifier.padding(start = left + width * PAW_X - buttonWidth / 2, top = 8.dp, end = left),
                            verticalArrangement = Arrangement.spacedBy(if (small) 8.dp else 16.dp),
                        ) {
                            words()
                            actions()
                        }
                    }
                }
            }
            else -> Column(
                content.padding(top = 56.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(40.dp, Alignment.CenterVertically),
            ) {
                Box(Modifier.width(width)) { words() }
                Box(Modifier.width(width), contentAlignment = Alignment.BottomEnd) {
                    Cat(width, height)
                    Box(Modifier.offset(y = 5.dp - height * (1f - PAW_Y))) { actions() }
                }
            }
        }
        if (phone && interactive) {
            Box(
                Modifier.padding(8.dp).size(44.dp).clip(CircleShape).background(brand.surfaceRaised)
                    .clickable(role = Role.Button, onClick = close).testTag("live.trouble.close"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Close", tint = brand.text)
            }
        }
    }
}

@Composable
private fun Cat(width: Dp, height: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.cat_retry), contentDescription = null, modifier = modifier.size(width, height).testTag("live.trouble.cat"))
}

@Composable
private fun TroubleButton(label: String, interactive: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    val phone = LocalPhone.current
    val lit = interactive && (phone || focused)
    // A media key can open the player before Android has switched out of touch mode.
    val input = when {
        !interactive -> Modifier
        phone -> Modifier.clickable(role = Role.Button, onClick = onClick)
        else -> Modifier.tileClickable(phone = false, onClick = onClick)
    }
    Box(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
            .background(if (lit) brand.focus else brand.surfaceRaised)
            .onFocusChanged { focused = it.isFocused }
            .then(input)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
            color = if (lit) brand.background else brand.text)
    }
}
