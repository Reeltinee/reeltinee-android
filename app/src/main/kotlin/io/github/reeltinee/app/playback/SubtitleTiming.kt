package io.github.reeltinee.app.playback

import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.SubtitleResult
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * How far text subtitles are shifted, in milliseconds: positive shows them later.
 * Steps of 0.1 s within plus and minus 10 s, remembered per item until the app closes.
 */
object SubtitleTiming {
    const val STEP_MS = 100L
    const val MAX_MS = 10_000L

    private val perItem = ConcurrentHashMap<String, Long>()

    fun clamp(ms: Long): Long = ms.coerceIn(-MAX_MS, MAX_MS)

    /** [steps] 0.1 s steps from [current] (negative: earlier), kept within the limits and on a step. */
    fun nudge(current: Long, steps: Int): Long = clamp((Math.round(current.toDouble() / STEP_MS) + steps) * STEP_MS)

    /** "+0.3 s", "-1.0 s" or "0.0 s". */
    fun label(ms: Long): String {
        val v = clamp(ms)
        val text = String.format(Locale.US, "%.1f s", Math.abs(v) / 1000.0)
        return when {
            v > 0 -> "+$text"
            v < 0 -> "-$text"
            else -> text
        }
    }

    /** The cue time to render against the player's [positionUs] when subtitles are shifted by [offsetMs]. */
    fun renderPositionUs(positionUs: Long, offsetMs: Long): Long = positionUs - offsetMs * 1000

    fun get(ref: String?): Long = if (ref == null) 0 else perItem[ref] ?: 0

    fun set(ref: String?, ms: Long) {
        if (ref == null) return
        val v = clamp(ms)
        if (v == 0L) perItem.remove(ref) else perItem[ref] = v
    }
}

/** What the search panel says; kept apart from the screen so it can be tested. */
object SubtitleSearchText {
    const val NO_RESULTS = "No subtitles found. Your server's Jellyfin may need a subtitle provider plugin."

    /** A few common choices; the person's own language goes first. */
    private val common = listOf("eng", "spa", "fra", "deu", "ita", "por", "nld", "swe", "nor", "dan", "fin", "pol", "rus", "jpn", "kor", "zho", "ara", "hin", "tur")

    /** [preferred] (the account's subtitle language, else the device's) first, then the common ones. */
    fun languages(preferred: String?): List<String> {
        val first = preferred?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.matches(Regex("[a-z]{2,3}")) }
        return if (first == null) common else listOf(first) + common.filter { it != first }
    }

    fun languageName(code: String): String = Locale.forLanguageTag(code).displayLanguage.ifEmpty { code }

    /** The account's choice, else the device's language as a 3-letter code. */
    fun defaultLanguage(accountChoice: String?, device: Locale = Locale.getDefault()): String? =
        accountChoice?.takeIf { it.isNotBlank() } ?: runCatching { device.isO3Language }.getOrNull()?.takeIf { it.isNotEmpty() }

    /** "OpenSubtitles · srt · 1,204 downloads", with "Hash match" apart (it has its own badge). */
    fun detail(r: SubtitleResult): String = listOfNotNull(
        r.provider?.takeIf { it.isNotBlank() },
        r.format?.takeIf { it.isNotBlank() },
        r.downloads.takeIf { it > 0 }?.let { String.format(Locale.US, "%,d %s", it, if (it == 1) "download" else "downloads") },
    ).joinToString(" · ")

    /**
     * What to say after a failed search or download; null for "signed out", which goes to
     * [onSignedOut] instead so the app signs out as it does after any other call.
     */
    fun failureOrSignOut(e: Throwable, download: Boolean, onSignedOut: (Throwable) -> Unit): String? {
        if (e is ClientError.SignedOut) {
            onSignedOut(e)
            return null
        }
        return failure(e, download)
    }

    fun failure(e: Throwable, download: Boolean): String = when {
        e is ClientError.Busy && e.status == 503 -> "Your server is restarting. Try again in a moment."
        e is ClientError.Busy -> "Too many requests. Wait a moment and try again."
        e is ClientError.Server && e.code == "subtitle_search_unavailable" -> "This title's source can't search for subtitles."
        download -> "Couldn't download that subtitle. Try again later."
        else -> "Couldn't search for subtitles. Try again later."
    }
}
