package io.github.reeltinee.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.reeltinee.app.playback.WatchNext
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // One session for the app's life: a configuration change keeps the screens and the player.
        // (A fresh launch of the demo catalog starts it afresh: debug builds and their tests.)
        val demo = Demo.mode(intent)
        val reuse = shared?.takeUnless { demo != null && savedInstanceState == null }
        session = reuse ?: Session(applicationContext, demo).also { shared = it }
        if (savedInstanceState == null) handle(intent)
        // A phone or tablet gets the touch layout; debug builds can ask for it on a TV (tests, screenshots).
        val phone = isPhone(this) || (BuildConfig.DEBUG && intent.getBooleanExtra("phone", false))
        if (phone) enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            CompositionLocalProvider(LocalPhone provides phone) {
                ReeltineeTheme(session.theme) {
                    ReeltineeApp(session)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    /** reeltinee://play?ref=…&t=…&title=…: Google TV's Continue watching row. */
    private fun handle(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != WatchNext.SCHEME || uri.host != "play") return
        val ref = uri.getQueryParameter("ref") ?: return
        session.pendingPlay = Play.Title(
            ref = ref,
            title = uri.getQueryParameter("title") ?: "",
            subtitle = uri.getQueryParameter("subtitle"),
            startMs = uri.getQueryParameter("t")?.toLongOrNull() ?: 0,
            image = uri.getQueryParameter("image"),
            episode = uri.getQueryParameter("episode") == "1",
        )
    }

    private companion object {
        var shared: Session? = null
    }
}
