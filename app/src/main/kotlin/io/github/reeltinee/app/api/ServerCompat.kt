package io.github.reeltinee.app.api

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The app's side of the server contract (the server repository's
 * server/docs/client-api.md): the API version it speaks, and the oldest
 * server release that has everything it calls.
 */
object ServerCompat {
    const val API_VERSION = "1"

    /** Raise this when the app starts calling an endpoint or field a release before it lacks. */
    const val MINIMUM_VERSION = "0.21.0"

    sealed interface Verdict {
        data object Supported : Verdict
        data class TooOld(val version: String) : Verdict
        data class OtherApi(val apiVersion: String) : Verdict
        /** The address answered, but not as a Reeltinee server does. */
        data object NotReeltinee : Verdict
    }

    fun check(info: ServerInfo): Verdict {
        if (info.apiVersion != API_VERSION) return Verdict.OtherApi(info.apiVersion)
        // A build that isn't a release (dev, a branch image) is taken as current.
        val have = release(info.version) ?: return Verdict.Supported
        val need = release(MINIMUM_VERSION) ?: return Verdict.Supported
        return if (compare(have, need) < 0) Verdict.TooOld(info.version) else Verdict.Supported
    }

    /** "v0.25.0" or "0.25.0" (a "-rc.1" or "+meta" suffix ignored) as [0, 25, 0]; null otherwise. */
    fun release(version: String): List<Int>? {
        var s = version.trim()
        if (s.startsWith("v")) s = s.drop(1)
        val core = s.split('-', '+', limit = 2).first()
        val parts = core.split('.').map { it.toIntOrNull() }
        if (parts.size != 3 || parts.any { it == null }) return null
        return parts.filterNotNull()
    }

    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in a.indices) {
            val c = a[i].compareTo(b[i])
            if (c != 0) return c
        }
        return 0
    }

    /** What the viewer is told, or null when the server will do. */
    fun message(verdict: Verdict): String? = when (verdict) {
        Verdict.Supported -> null
        is Verdict.TooOld ->
            "This server runs version ${verdict.version}. The app needs version $MINIMUM_VERSION or newer: ask whoever runs the server to update it."
        is Verdict.OtherApi ->
            "This server speaks version ${verdict.apiVersion} of the server API, and this app speaks version $API_VERSION. Update the app, or ask whoever runs the server."
        Verdict.NotReeltinee ->
            "That address didn't answer like a Reeltinee server. Check the address, or ask whoever runs the server to update it to version $MINIMUM_VERSION or newer."
    }

    /**
     * A typed address as the app uses it: https:// added when it has no scheme, only
     * the origin (the server answers at its root; a path, query or trailing slash goes);
     * null when it isn't a web address or carries a user name or password, which would
     * otherwise be kept with the server and shown in the pairing QR code.
     */
    fun normalize(value: String): String? {
        var s = value.trim()
        if (s.isEmpty()) return null
        if (!s.contains("://")) s = "https://$s"
        s = s.trimEnd('/')
        if (!s.startsWith("https://", ignoreCase = true) && !s.startsWith("http://", ignoreCase = true)) return null
        // OkHttp's own parser: what it can't use (a bad port, no host) is no address.
        val url = s.toHttpUrlOrNull() ?: return null
        if (url.host.isEmpty() || url.host == "/") return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty() || s.substringAfter("://").substringBefore('/').contains('@')) return null
        return url.newBuilder().encodedPath("/").query(null).fragment(null).build().toString().trimEnd('/')
    }
}
