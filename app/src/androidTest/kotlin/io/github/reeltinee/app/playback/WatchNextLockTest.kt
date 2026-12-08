package io.github.reeltinee.app.playback

import android.annotation.SuppressLint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.TokenStore
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Google TV's Continue watching row: a play saved after the session was lost doesn't come back. */
@RunWith(AndroidJUnit4::class)
class WatchNextLockTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val client = ReeltineeClient("http://127.0.0.1:9/".toHttpUrl(), TokenStore.Memory())
    private val film = Watching("lock-test-film", "A Film", null, null, false, 30 * 60_000L, 100 * 60_000L)

    @SuppressLint("RestrictedApi")
    private fun refs(): List<String> =
        context.contentResolver.query(TvContractCompat.WatchNextPrograms.CONTENT_URI, WatchNextProgram.PROJECTION, null, null, null)
            ?.use { c -> buildList { while (c.moveToNext()) add(WatchNextProgram.fromCursor(c).internalProviderId) } }
            .orEmpty()

    @Before fun tvOnly() {
        // Phones have no TV provider: nothing to check there.
        assumeTrue(context.packageManager.hasSystemFeature("android.software.leanback"))
        runBlocking { WatchNext.clear(context) }
    }

    @After fun clean() = runBlocking { WatchNext.clear(context) }

    @Test fun anUnwantedUpdateAddsNothing() = runBlocking {
        WatchNext.update(context, client, film) { false }
        assertEquals(emptyList<String>(), refs())
        WatchNext.update(context, client, film)
        assertEquals(listOf("lock-test-film"), refs())
        WatchNext.clear(context)
        assertEquals(emptyList<String>(), refs())
    }
}
