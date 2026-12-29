package io.github.reeltinee.app.ui.screens

import android.graphics.Bitmap
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import io.github.reeltinee.app.ui.DeviceWord
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.Portrait
import io.github.reeltinee.app.ui.tap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.github.reeltinee.app.Pairing
import io.github.reeltinee.app.Session
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.PairStart
import io.github.reeltinee.app.pairLinkUrl
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalServices
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Google TV's sign-in layout: the brand and what to do on the left, the one thing to act on at the right. */
@Composable
private fun SplitScreen(left: @Composable () -> Unit, right: @Composable () -> Unit) {
    val brand = LocalBrand.current
    // A phone upright: one column, the thing to act on under what to do, scrolling if it must.
    if (Portrait) {
        Column(
            Modifier.fillMaxSize().background(brand.background).systemBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
        ) {
            left()
            Spacer(Modifier.height(32.dp))
            right()
        }
        return
    }
    val phone = LocalPhone.current
    Row(
        Modifier.fillMaxSize().background(brand.background).then(if (phone) Modifier.systemBarsPadding().imePadding() else Modifier)
            .padding(horizontal = if (phone) 24.dp else 72.dp, vertical = if (phone) 16.dp else 32.dp),
    ) {
        Column(Modifier.weight(1f).fillMaxHeight().then(if (phone) Modifier.verticalScroll(rememberScrollState()) else Modifier), verticalArrangement = Arrangement.Center) { left() }
        Spacer(Modifier.width(if (phone) 32.dp else 56.dp))
        Column(Modifier.weight(1f).fillMaxHeight().then(if (phone) Modifier.verticalScroll(rememberScrollState()) else Modifier), verticalArrangement = Arrangement.Center) { right() }
    }
}

@Composable
private fun BrandHeader(title: String, body: String) {
    val brand = LocalBrand.current
    Image(painterResource(brand.wordmark), contentDescription = "Reeltinee", modifier = Modifier.height(48.dp))
    Spacer(Modifier.height(20.dp))
    Text(title, style = MaterialTheme.typography.displaySmall, color = brand.text)
    Spacer(Modifier.height(12.dp))
    Text(body, style = MaterialTheme.typography.bodyLarge, color = brand.textMuted)
}

@Composable
fun ServerScreen(session: Session) {
    val brand = LocalBrand.current
    val scope = rememberCoroutineScope()
    // A connect link fills the field in (again, if another link comes while the screen is open).
    val offered = session.offeredServer?.removePrefix("https://")
    var address by remember(offered) { mutableStateOf(offered ?: session.server.removePrefix("https://")) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var fieldFocused by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val button = remember { FocusRequester() }
    var localNetwork: ManagedActivityResultLauncher<String, Boolean>? = null

    val context = LocalContext.current
    fun choose(askedForLocal: Boolean) {
        busy = true
        error = null
        scope.launch {
            when (val c = session.setServer(address)) {
                Session.Choice.Chosen -> {}
                Session.Choice.NotAnAddress -> error = "That isn't a web address. Type it as it appears in your browser, like tv.example.com."
                is Session.Choice.Refused -> {
                    error = c.message
                    // Android 17 asks before an app reaches the home network: a server there
                    // can't be reached until the viewer allows it.
                    if (!askedForLocal && c.unreachable && LocalNetwork.needed(context)) {
                        busy = false
                        localNetwork?.launch(LocalNetwork.PERMISSION)
                        return@launch
                    }
                }
            }
            busy = false
        }
    }
    localNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) choose(askedForLocal = true)
        else error = "Reeltinee can't reach servers on your home network until you allow it in Settings, Apps, Reeltinee, Permissions."
    }

    fun submit() {
        if (!busy) choose(askedForLocal = false)
    }

    BackHandler(enabled = session.server.isNotEmpty()) { session.keepServer() }

    SplitScreen(
        left = { BrandHeader("Every day's a matinee.", "Watch live TV, movies and shows from your own Reeltinee server. Whoever runs it can tell you its address.") },
        right = {
            Text("Server address", style = MaterialTheme.typography.titleMedium, color = brand.text)
            Spacer(Modifier.height(12.dp))
            BasicTextField(
                value = address,
                onValueChange = { address = it; error = null },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge.copy(color = brand.text),
                cursorBrush = SolidColor(brand.accentText),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(field).onFocusChanged { fieldFocused = it.isFocused },
                decorationBox = { inner ->
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(brand.surface)
                            .border(BorderStroke(if (fieldFocused) 3.dp else 1.dp, if (fieldFocused) brand.focus else brand.surfaceRaised), RoundedCornerShape(14.dp))
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                    ) {
                        if (address.isEmpty()) Text("tv.example.com", style = MaterialTheme.typography.titleLarge, color = brand.textMuted)
                        inner()
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            Text(
                error ?: if (offered != null && address == offered) "Filled in from your link. Check it's the address you were given, then Continue."
                else if (LocalPhone.current) "As it appears in your browser, like tv.example.com." else "Select the box to type with the remote or your voice.",
                style = MaterialTheme.typography.bodyMedium,
                color = if (error != null) brand.accentText else brand.textMuted,
            )
            Spacer(Modifier.height(24.dp))
            Button(
                // With nothing typed yet, the button opens the keyboard: the TV's keyboard covers half
                // the screen, so it comes up when asked, not as soon as the screen opens.
                onClick = { if (address.isBlank()) runCatching { field.requestFocus() } else submit() },
                enabled = !busy,
                modifier = Modifier.focusRequester(button).tap { if (busy) Unit else if (address.isBlank()) runCatching { field.requestFocus() } else submit() },
                colors = ButtonDefaults.colors(containerColor = brand.action, contentColor = brand.actionText, focusedContainerColor = brand.focus, focusedContentColor = brand.background),
            ) { Text(if (busy) "Checking…" else if (address.isBlank()) "Type the address" else "Continue") }
        },
    )
    // The remote starts on the button; a phone shows no focus until something is touched.
    val phone = LocalPhone.current
    LaunchedEffect(Unit) { if (!phone) runCatching { button.requestFocus() } }
}

private const val PAIR_RETRY_MS = 5_000L

/** A TV pairing code on screen: asked for, polled until approved, and a fresh one when it lapses. */
class PairingState(private val abandon: (Pairing) -> Unit) {
    var pair by mutableStateOf<PairStart?>(null)
        internal set
    var error by mutableStateOf<String?>(null)
        internal set
    internal var approved: Pair<Pairing, Me>? = null
        private set
    private var disposed = false

    // Once approved, the code is spent. The screen owns the session only
    // while waiting to retry discovery. A successful handoff transfers it.
    internal suspend fun finish(pairing: Pairing, me: Me, adopt: suspend (Pairing, Me) -> Unit) {
        pair = null
        approved = null
        try {
            adopt(pairing, me)
        } catch (_: ClientError.SignedOut) {
            pairing.client.retire()
            error = "This sign-in expired. Try again for a new code."
        } catch (_: Session.ProfileLookupFailed) {
            if (disposed) abandon(pairing) else approved = pairing to me
            error = "Couldn't load profiles. Try again when your server is reachable."
        } catch (e: kotlinx.coroutines.CancellationException) {
            abandon(pairing)
            throw e
        }
    }

    internal fun dispose() {
        disposed = true
        val pending = approved
        approved = null
        pending?.let { abandon(it.first) }
    }

    internal var attempt by mutableStateOf(0)

    fun retry() {
        attempt++
    }
}

/**
 * Runs a pairing for as long as the caller is on screen: [onApproved] once someone approves
 * the code. Leaving ends the code on the server (a code lasts only while the TV shows it).
 */
@Composable
fun rememberPairing(session: Session, onApproved: suspend (Pairing, Me) -> Unit): PairingState {
    val state = remember(session) { PairingState(session::drop) }
    DisposableEffect(state) { onDispose { state.dispose() } }
    val phone = LocalPhone.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, state.attempt) {
        state.error = null
        state.pair = null
        state.approved?.let { (pairing, me) ->
            state.finish(pairing, me, onApproved)
            return@LaunchedEffect
        }
        val pairing = session.newPairing()
        val client = pairing.client
        val start = try {
            client.pairStart(session.deviceName, if (phone) "android" else "androidtv")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            state.error = e.message ?: "Couldn't reach your server."
            return@LaunchedEffect
        }
        state.pair = start
        val until = System.currentTimeMillis() + start.expiresIn * 1000L
        var signedIn = false
        var refused = false
        try {
            while (System.currentTimeMillis() < until) {
                delay(start.interval.coerceAtLeast(1) * 1000L)
                try {
                    val me = client.pairPoll(start.deviceSecret)
                    if (me != null) {
                        signedIn = true
                        state.finish(pairing, me, onApproved)
                        return@LaunchedEffect
                    }
                } catch (e: ClientError.Busy) {
                    delay(e.retryAfterSeconds * 1000)
                } catch (e: ClientError.Server) {
                    if (e.status in 400..499) { refused = true; break }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Offline for a moment: keep asking until the code lapses.
                }
            }
        } finally {
            // Leaving the screen (or a fresh code) ends this one on the server: a code
            // lasts only while the TV shows it.
            if (!signedIn) withContext(NonCancellable) { client.pairCancel(start.deviceSecret) }
        }
        // The code lapsed: a fresh one, as a TV app does. After a refusal, a pause first, so a
        // server that keeps refusing isn't asked for codes as fast as the network goes.
        if (refused) delay(PAIR_RETRY_MS)
        // A code is asked for only while the screen can be seen. The one showing is still
        // polled in the background (a phone approving in its browser), but one that lapses
        // there isn't replaced, code after code, until the app comes back.
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
        state.attempt++
    }
    return state
}

/** The code to scan: a phone's opens the server's Pair page; a TV's the app on the approving phone. */
@Composable
internal fun PairCode(session: Session, p: PairStart, size: androidx.compose.ui.unit.Dp) {
    val phone = LocalPhone.current
    val link = "${session.server}/pair"
    val qrUrl = if (phone) "$link?code=${java.net.URLEncoder.encode(p.code, "UTF-8")}" else pairLinkUrl(session.server, p.code)
    val qr = remember(qrUrl) { qr(qrUrl, 512) }
    Box(Modifier.size(size).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp)) {
        Image(qr.asImageBitmap(), contentDescription = "Sign-in code to scan", filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize())
    }
}

@Composable
fun PairScreen(session: Session) {
    val brand = LocalBrand.current
    val state = rememberPairing(session) { pairing, me -> session.paired(pairing, me) }
    val pair = state.pair
    val error = state.error
    val change = remember { FocusRequester() }
    val phone = LocalPhone.current

    val link = "${session.server}/pair"
    val context = LocalContext.current
    // On a phone, approve right here: the server's Pair page opens in the browser, signed in to
    // Reeltinee there (or signing in), and the app signs in by itself once it's approved.
    fun approveHere() {
        val p = pair ?: return
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$link?code=${java.net.URLEncoder.encode(p.code, "UTF-8")}"))) }
    }
    SplitScreen(
        left = {
            if (phone) {
                BrandHeader("Sign in", "Approve this $DeviceWord from Reeltinee in your browser, here or on any device that's signed in.")
                Spacer(Modifier.height(20.dp))
                Step("1", "Choose Approve in browser below, or on another device go to")
                Text(link.removePrefix("https://"), style = MaterialTheme.typography.titleMedium, color = brand.accentText, modifier = Modifier.padding(start = 44.dp, bottom = 12.dp))
                Step("2", "Sign in there if it asks, and check the code matches")
                Step("3", "Choose Approve, then come back. The app signs in by itself.")
                Spacer(Modifier.height(16.dp))
                Row {
                    Button(onClick = { approveHere() }, enabled = pair != null, modifier = Modifier.tap { approveHere() }) { Text("Approve in browser") }
                    Spacer(Modifier.width(12.dp))
                    OutlinedButton(onClick = { session.changeServer() }, modifier = Modifier.focusRequester(change).tap { session.changeServer() }) {
                        Text("Use another server")
                    }
                }
                return@SplitScreen
            }
            BrandHeader("Sign in with your phone", "No typing on the TV. Use a phone or computer that's signed in to Reeltinee.")
            Spacer(Modifier.height(20.dp))
            Step("1", "Scan the code with your phone's camera, or go to")
            Text(link.removePrefix("https://"), style = MaterialTheme.typography.titleLarge, color = brand.accentText, modifier = Modifier.padding(start = 44.dp, bottom = 12.dp))
            Step("2", "Check the code matches the one on the TV")
            Step("3", "Choose Approve. The TV signs in by itself.")
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = { session.changeServer() }, modifier = Modifier.focusRequester(change)) {
                Text("Use another server")
            }
        },
        right = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val p = pair
                when {
                    error != null -> {
                        Text(error, style = MaterialTheme.typography.titleMedium, color = brand.accentText, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(20.dp))
                        Button(onClick = { state.retry() }, modifier = Modifier.tap { state.retry() }) { Text("Try again") }
                    }
                    p == null -> Text("Getting a code…", style = MaterialTheme.typography.titleMedium, color = brand.textMuted)
                    else -> {
                        PairCode(session, p, if (phone) 180.dp else 232.dp)
                        Spacer(Modifier.height(24.dp))
                        Text(p.code, style = (if (phone) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayMedium).copy(letterSpacing = 6.sp), color = brand.text)
                        Spacer(Modifier.height(6.dp))
                        Text("Waiting for approval…", style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
                    }
                }
            }
        },
    )
    LaunchedEffect(Unit) { if (!phone) runCatching { change.requestFocus() } }
}

@Composable
private fun Step(n: String, text: String) {
    val brand = LocalBrand.current
    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(15.dp)).background(brand.surfaceRaised), contentAlignment = Alignment.Center) {
            Text(n, style = MaterialTheme.typography.labelLarge, color = brand.text)
        }
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = brand.text)
    }
}

/** A QR code of [text], black on white with no quiet zone (the caller pads it on white). */
internal fun qr(text: String, size: Int): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 0))
    val px = IntArray(m.width * m.height) { if (m.get(it % m.width, it / m.width)) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
    return Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888)
}


/** Android 17's permission to reach the home network. */
object LocalNetwork {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    fun needed(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 37 && context.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED
}
