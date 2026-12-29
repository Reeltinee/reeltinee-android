package io.github.reeltinee.app

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.reeltinee.app.api.PlayClient
import io.github.reeltinee.app.playback.WatchNext
import io.github.reeltinee.app.ui.LocalEnterPip
import io.github.reeltinee.app.ui.LocalInPip
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.ReeltineeApp
import io.github.reeltinee.app.ui.ReeltineeTheme
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.isPhone
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider

class MainActivity : ComponentActivity() {
    private lateinit var session: Session
    private var phoneLayout = false
    private var inPipMode by mutableStateOf(false)

    private fun canSystemPip(): Boolean =
        phoneLayout && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun tryEnterPip(): Boolean {
        if (!canSystemPip() || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
            enterPictureInPictureMode(params)
        }.getOrDefault(false)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // One session for the app's life: a configuration change keeps the screens and the player.
        // (A fresh launch of the demo catalog starts it afresh: debug builds and their tests.)
        val demo = Demo.mode(intent)
        val reuse = shared?.takeUnless { demo != null && savedInstanceState == null }
        session = reuse ?: Session(applicationContext, demo).also { shared = it }
        // A phone or tablet gets the touch layout; debug builds can ask for it on a TV (tests, screenshots).
        phoneLayout = isPhone(this) || (BuildConfig.DEBUG && intent.getBooleanExtra("phone", false))
        PlayClient.name = if (isPhone(this)) "android" else "android-tv"
        if (savedInstanceState == null) handle(intent)
        if (phoneLayout) enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            val enterPip: (() -> Boolean)? = if (canSystemPip()) ({ tryEnterPip() }) else null
            CompositionLocalProvider(
                LocalPhone provides phoneLayout,
                LocalInPip provides inPipMode,
                LocalEnterPip provides enterPip,
            ) {
                ReeltineeTheme(session.theme) {
                    ReeltineeApp(session)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Back after a long while: "Who's watching?" again, when the setting asks (IdleRule).
        if (!session.checkIdle()) session.refreshHousehold()
    }

    // The first press after a long idle opens "Who's watching?" and goes no further.
    // (Activity.dispatchKeyEvent is public; androidx.core's ComponentActivity marks its override restricted.)
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN && session.interacted()) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN && session.interacted()) return true
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        val uri = intent?.data ?: return
        // Reopened from Recents, the activity gets the old link again: that TV has moved on, and
        // that play was watched (or left) already.
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (uri.scheme.equals("https", ignoreCase = true)) {
            if (fromHistory) return
            if (phoneLayout) parsePairLink(uri.toString())?.let { session.pendingPair = it }
            // The member portal's link: it only fills in the address on the server screen.
            parseConnectLink(uri.toString())?.let(session::offerServer)
            return
        }
        // Google TV's Continue watching row opens reeltinee://play.
        if (uri.scheme != WatchNext.SCHEME || uri.host != "play" || fromHistory) return
        val ref = uri.getQueryParameter("ref") ?: return
        session.pendingPlay = Play.Title(
            fromLink = true,
            ref = ref,
            title = uri.getQueryParameter("title") ?: "",
            subtitle = uri.getQueryParameter("subtitle"),
            startMs = uri.getQueryParameter("t")?.toLongOrNull() ?: 0,
            // Any app can send this link: artwork only from the server itself.
            image = serverImage(uri.getQueryParameter("image"), session.server),
            episode = uri.getQueryParameter("episode") == "1",
        )
    }

    private companion object {
        var shared: Session? = null
    }
}
