package io.github.reeltinee.app.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.Preferences
import io.github.reeltinee.app.api.ReeltineeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Duration
import java.time.Instant

/**
 * Home's welcome for a new member, as the web app has it (reeltinee web/src/components/FirstRun.tsx):
 * pick favorite channels, then a subtitle language, then done. Offered once per person; any
 * device that finishes or skips it marks it done for all. Also the notice for a person whose
 * media server library isn't linked yet.
 */
object FirstRunModel {
    /**
     * Whether Home offers the first run: preferences loaded ([prefs] not null), a new member
     * (nothing watched yet) who isn't a kids profile, hasn't done it, and has no favorite channels.
     */
    fun wants(prefs: Preferences?, me: Me?, favoriteChannels: Int): Boolean =
        prefs != null && me != null && me.newMember && !me.kids && !prefs.firstRunDone && favoriteChannels == 0

    /** How many channels Home's favorites row holds. */
    fun favoriteChannels(home: HomeRows?): Int =
        home?.rows?.firstOrNull { it.id == "favorites" }?.items.orEmpty().count { it.isChannel }

    /** The library notice's title and body, or null when Home shows none. */
    data class Notice(val title: String, val body: String)

    const val NOTICE_TITLE = "Your library isn't connected yet"
    const val NOTICE_MEMBER = "Live TV works now. Movies and shows appear once your server's admin links your account to it."
    // The app has no Sources screen: the admin links accounts on the web.
    const val NOTICE_ADMIN = "Live TV works now. To see movies and shows, link your media server account in Settings → Sources on the web."

    const val NO_SOURCES_TITLE = "No channels or library yet"
    const val NO_SOURCES_MEMBER = "Live TV channels and your library will show up here once your server's admin adds channels or links your account."
    const val NO_SOURCES_ADMIN = "Add an IPTV source for Live TV or connect a media server in Settings → Sources on the web."

    fun notice(me: Me?): Notice? = when {
        me?.library != "not_connected" -> null
        me.isAdmin -> Notice(NOTICE_TITLE, NOTICE_ADMIN)
        else -> Notice(NOTICE_TITLE, NOTICE_MEMBER)
    }

    fun noSourcesNotice(me: Me?): Notice =
        if (me?.isAdmin == true) Notice(NO_SOURCES_TITLE, NO_SOURCES_ADMIN)
        else Notice(NO_SOURCES_TITLE, NO_SOURCES_MEMBER)

    /** The languages a person can pick for subtitles, by the ISO 639-2 codes the server matches (as on the web). */
    val LANGUAGES: List<Pair<String, String>> = listOf(
        "eng" to "English", "spa" to "Spanish", "fre" to "French", "ger" to "German", "ita" to "Italian",
        "por" to "Portuguese", "dut" to "Dutch", "swe" to "Swedish", "nor" to "Norwegian", "dan" to "Danish",
        "fin" to "Finnish", "pol" to "Polish", "cze" to "Czech", "hun" to "Hungarian", "gre" to "Greek",
        "tur" to "Turkish", "rus" to "Russian", "ara" to "Arabic", "heb" to "Hebrew", "hin" to "Hindi",
        "jpn" to "Japanese", "kor" to "Korean", "chi" to "Chinese",
    )

    /** [LANGUAGES] with [code] in it: a language set elsewhere still shows. */
    fun languagesWith(code: String): List<Pair<String, String>> =
        if (code.isEmpty() || LANGUAGES.any { it.first == code }) LANGUAGES else LANGUAGES + (code to code.uppercase())

    const val SAVE_FAILED = "That didn't save. Check your connection and try again."
    const val CHANNELS_FAILED = "The channels could not be loaded. You can save channels later in Live TV."

    /** The done step's text. */
    fun doneText(picked: Int): String {
        val lead = when (picked) {
            0 -> ""
            1 -> "Your channel is in Saved. "
            else -> "Your $picked channels are in Saved. "
        }
        return lead + "Live TV has the full guide, and Movies and Shows hold your library."
    }

    /** The channels step's count line. */
    fun pickedText(picked: Int): String = when (picked) {
        0 -> "None picked yet"
        1 -> "1 channel picked"
        else -> "$picked channels picked"
    }
}

/** What the first run asks of the server. */
interface FirstRunApi {
    /** Every channel, in the guide's order. */
    suspend fun channels(): List<Channel>
    suspend fun favorite(ref: String)
    /** Marks the first run done, nothing else. */
    suspend fun skip()
    /** Saves the subtitle choice ("" for off) and marks the first run done. */
    suspend fun finish(subtitleLanguage: String)
}

/** A minute of the guide covers the current program and the channels available to this profile. */
internal suspend fun ReeltineeClient.currentChannels(): List<Channel> {
    val from = Instant.now()
    val to = from.plus(Duration.ofMinutes(1))
    val out = mutableListOf<Channel>()
    var cursor: String? = null
    repeat(4) {
        val page = guide(from, to, category = null, cursor = cursor, limit = 500)
        out += page.channels.map { it.channel.copy(now = LiveTv.on(it, from) ?: it.channel.now) }
        cursor = page.next?.takeIf { it.isNotEmpty() } ?: return out.distinctBy { it.ref }
    }
    return out.distinctBy { it.ref }
}

/** The server's first run calls. Channels come from the guide, as the web asks it: up to 500 a page, a few pages at most. */
fun ReeltineeClient.firstRunApi(): FirstRunApi = object : FirstRunApi {
    override suspend fun channels() = currentChannels()
    override suspend fun favorite(ref: String) = setFavorite(ref, true)
    override suspend fun skip() { skipFirstRun() }
    override suspend fun finish(subtitleLanguage: String) { finishFirstRun(subtitleLanguage) }
}

/**
 * The first run's steps and choices. Back on a later step goes back a step; only Skip setup (or
 * Back on the first step) skips. A failed save keeps it open, saying so; [closed] turns true once
 * it is saved or skipped.
 */
class FirstRunState(private val api: FirstRunApi, prefs: Preferences) {
    enum class Step { Channels, Subtitles, Done }

    var step by mutableStateOf(Step.Channels)
        private set
    /** The channels to pick from; null while loading. */
    var channels by mutableStateOf<List<Channel>?>(null)
        private set
    var loadFailed by mutableStateOf(false)
        private set
    var picked by mutableStateOf<Set<String>>(emptySet())
        private set
    /** The subtitle language, an ISO 639-2 code; empty for off. */
    var subtitleLanguage by mutableStateOf(if (prefs.subtitles == "on") prefs.subtitleLanguage.ifEmpty { "eng" } else "")
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var closed by mutableStateOf(false)
        private set

    private val hasChannels get() = !channels.isNullOrEmpty()

    /** Loads the channels. With none at all (a library-only server) it goes straight to subtitles. */
    suspend fun load() {
        try {
            val list = api.channels()
            channels = list
            if (list.isEmpty() && step == Step.Channels) step = Step.Subtitles
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadFailed = true
        }
    }

    fun toggle(ref: String) {
        picked = if (ref in picked) picked - ref else picked + ref
    }

    fun next() {
        step = when (step) {
            Step.Channels -> Step.Subtitles
            Step.Subtitles, Step.Done -> Step.Done
        }
    }

    /** Back (also the system Back): a step back, or on the first step, skip. Nothing while saving. */
    suspend fun back() {
        if (busy) return
        when {
            step == Step.Done -> step = Step.Subtitles
            step == Step.Subtitles && hasChannels -> step = Step.Channels
            else -> skip()
        }
    }

    /** Skip setup: marks it done and changes nothing else. */
    suspend fun skip() = save { api.skip(); true }

    /**
     * Start watching: favorites each picked channel, then saves the subtitle choice and marks it
     * done. A channel that failed stays picked for another try; what was saved stays saved.
     */
    suspend fun finish() = save {
        val tried = picked.toList()
        val failed = coroutineScope {
            tried.map { ref ->
                async {
                    try { api.favorite(ref); null } catch (e: CancellationException) { throw e } catch (_: Exception) { ref }
                }
            }.awaitAll().filterNotNull().toSet()
        }
        if (failed.isNotEmpty()) {
            picked = failed
            false
        } else {
            api.finish(subtitleLanguage)
            true
        }
    }

    private suspend fun save(work: suspend () -> Boolean) {
        if (busy) return
        busy = true
        error = null
        val ok = try { work() } catch (e: CancellationException) { busy = false; throw e } catch (_: Exception) { false }
        busy = false
        if (ok) closed = true else error = FirstRunModel.SAVE_FAILED
    }
}
