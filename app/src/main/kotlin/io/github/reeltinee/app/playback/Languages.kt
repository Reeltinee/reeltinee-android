package io.github.reeltinee.app.playback

import io.github.reeltinee.app.api.Preferences
import java.util.Locale

/**
 * Language codes as tracks and preferences carry them: ISO 639-1 ("en"), ISO 639-2 terminology
 * ("eng", "deu") or bibliographic ("ger", "fre"), sometimes with a region ("en-US").
 */
object LanguageCodes {
    /** ISO 639-2/B codes that differ from the terminology ones Java knows. */
    private val bibliographic = mapOf(
        "alb" to "sq", "arm" to "hy", "baq" to "eu", "bur" to "my", "chi" to "zh", "cze" to "cs", "dut" to "nl",
        "fre" to "fr", "geo" to "ka", "ger" to "de", "gre" to "el", "ice" to "is", "mac" to "mk", "mao" to "mi",
        "may" to "ms", "per" to "fa", "rum" to "ro", "slo" to "sk", "tib" to "bo", "wel" to "cy",
    )

    /** Three-letter terminology codes to two-letter ones ("eng" to "en"), from the JVM's own table. */
    private val threeToTwo: Map<String, String> by lazy {
        Locale.getISOLanguages().mapNotNull { two -> runCatching { Locale.forLanguageTag(two).isO3Language }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { it to two } }.toMap()
    }

    /**
     * The language alone, as a lowercase two-letter code where one exists ("eng-US" and "en" both give
     * "en"); null for an empty, undetermined or unreadable code.
     */
    fun base(code: String?): String? {
        val primary = code?.trim()?.substringBefore('-')?.substringBefore('_')?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        if (primary == "und" || primary == "mul" || primary == "zxx" || !primary.all { it in 'a'..'z' }) return null
        return when (primary.length) {
            2 -> primary
            3 -> bibliographic[primary] ?: threeToTwo[primary] ?: primary
            else -> null
        }
    }

    fun same(a: String?, b: String?): Boolean = base(a)?.let { it == base(b) } ?: false

    /** "English", in the device's language; the code itself when the device doesn't know it. */
    fun displayName(code: String?, inLocale: Locale = Locale.getDefault()): String? {
        val b = base(code) ?: return null
        val name = Locale.forLanguageTag(b).getDisplayLanguage(inLocale)
        return name.takeIf { it.isNotEmpty() && !it.equals(b, ignoreCase = true) }?.replaceFirstChar { it.titlecase(inLocale) } ?: code
    }
}

/**
 * The profile's languages (server preferences): audio and subtitle languages in order, up to
 * [MAX] each, and when subtitles show ([OFF], [ON] or [AUTO]; null from a server that doesn't say,
 * whose own choice of text track then stands).
 */
data class LanguagePrefs(val audio: List<String>, val subtitles: List<String>, val mode: String?) {
    /** The languages that count as the profile's own for [AUTO]: audio's, or subtitles' when audio has none. */
    val own: List<String> get() = audio.ifEmpty { subtitles }

    /** Subtitle languages to look for, in order: the subtitle languages, then the audio ones. */
    val textOrder: List<String> get() = (subtitles + audio).distinctBy { LanguageCodes.base(it) ?: it }

    /**
     * The text languages to prefer while audio in [audioLanguage] plays: null for subtitles off (forced
     * ones still show), else [textOrder]. With [AUTO] they show only when the audio isn't one of the
     * profile's languages; audio whose language isn't known keeps them off.
     */
    fun textLanguagesFor(audioLanguage: String?): List<String>? = when (mode) {
        ON -> textOrder
        AUTO -> {
            val known = LanguageCodes.base(audioLanguage)
            if (known == null || own.isEmpty() || own.any { LanguageCodes.same(it, known) }) null else textOrder.ifEmpty { null }
        }
        else -> null
    }

    companion object {
        const val MAX = 4
        const val OFF = "off"
        const val ON = "on"
        const val AUTO = "auto"
        val MODES = listOf(OFF, ON, AUTO)

        /**
         * From the server's preferences: the lists when it sends them, else the single languages of an
         * older server.
         */
        fun of(p: Preferences): LanguagePrefs {
            fun clean(list: List<String>) = list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX)
            return LanguagePrefs(
                audio = clean(p.audioLanguages ?: listOf(p.audioLanguage)),
                subtitles = clean(p.subtitleLanguages ?: listOf(p.subtitleLanguage)),
                mode = p.subtitles?.takeIf { it in MODES },
            )
        }

        /** Whether the server keeps ordered lists and the automatic choice (newer servers). */
        fun listsSupported(p: Preferences): Boolean = p.audioLanguages != null
    }
}

/** What the player's menus call a track: its language by name rather than a raw code. */
object TrackNames {
    /**
     * [label] as the stream names it, unless it is only a language code ("eng", "en") or the language's
     * name itself; then the language's name. A real label ("Commentary") keeps the language beside it.
     */
    fun name(label: String?, language: String?, inLocale: Locale = Locale.getDefault()): String? {
        val lang = LanguageCodes.displayName(language, inLocale)?.takeIf { LanguageCodes.base(language) != null }
        val l = label?.trim()?.takeIf { it.isNotEmpty() }
        if (l == null) return lang
        // A code the device can name ("eng", "EN"); "TV" or "Sub" aren't languages and stay as they are.
        val labelName = if (l.length in 2..3 && l.all { it in 'a'..'z' || it in 'A'..'Z' }) LanguageCodes.displayName(l, inLocale) else null
        if (labelName != null && !labelName.equals(l, ignoreCase = true)) return labelName
        if (lang == null || l.contains(lang, ignoreCase = true)) return l
        return "$l · $lang"
    }
}
