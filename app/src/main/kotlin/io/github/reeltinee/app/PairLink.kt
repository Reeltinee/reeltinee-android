package io.github.reeltinee.app

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

data class PairLink(val server: String, val code: String)

fun parsePairLink(uri: String): PairLink? {
    val link = parseUri(uri) ?: return null
    if (!link.scheme.equals("https", ignoreCase = true) ||
        !link.host.equals("reeltinee.app", ignoreCase = true) ||
        link.rawUserInfo != null ||
        (link.rawPath != "/pair" && link.rawPath != "/pair/")
    ) return null

    val fragment = formFields(link.rawFragment)
    val query by lazy { formFields(link.rawQuery) }
    val server = serverOrigin(fragment["s"] ?: query["s"] ?: return null) ?: return null
    val code = (fragment["c"] ?: query["c"] ?: return null)
        .uppercase(Locale.ROOT).replace(" ", "").replace("-", "")
    if (!PAIR_CODE.matches(code)) return null
    return PairLink(server, code.substring(0, 4) + "-" + code.substring(4))
}

/**
 * A member portal's link that fills in the server address: `https://reeltinee.app/connect#s=<origin>`.
 * Only a bare origin is accepted (scheme, host, port): a path, query, fragment or user name in it
 * means the link is not one we made, so it is refused rather than trimmed. Returns the origin.
 */
fun parseConnectLink(uri: String): String? {
    val link = parseUri(uri) ?: return null
    if (!link.scheme.equals("https", ignoreCase = true) ||
        !link.host.equals("reeltinee.app", ignoreCase = true) ||
        link.rawUserInfo != null ||
        (link.rawPath != "/connect" && link.rawPath != "/connect/")
    ) return null
    val fragment = formFields(link.rawFragment)
    val query by lazy { formFields(link.rawQuery) }
    val value = fragment["s"] ?: query["s"] ?: return null
    val server = parseUri(value) ?: return null
    if (server.rawQuery != null || server.rawFragment != null ||
        (server.rawPath ?: "").let { it != "" && it != "/" }
    ) return null
    return serverOrigin(value)
}

/** The member portal's link for [server]. */
fun connectLinkUrl(server: String): String =
    "https://reeltinee.app/connect#s=${URLEncoder.encode(serverOrigin(server) ?: server, "UTF-8")}"

fun sameServer(a: String, b: String): Boolean {
    val origin = serverOrigin(a) ?: return false
    return origin == serverOrigin(b)
}

/**
 * An artwork path from a link any app can send (Google TV's Continue watching row): a path on
 * [server], or a URL on it. Anything else, null: the app fetches artwork only from the server.
 */
fun serverImage(image: String?, server: String): String? {
    if (image.isNullOrEmpty()) return null
    if (image.startsWith("/") && !image.startsWith("//") && '\\' !in image) return image
    return image.takeIf { serverOrigin(it) != null && sameServer(it, server) }
}

/** The TV sign-in QR code's link. Only the server's origin goes in: never a path, user name or password. */
fun pairLinkUrl(server: String, code: String): String =
    "https://reeltinee.app/pair#s=${URLEncoder.encode(serverOrigin(server) ?: server, "UTF-8")}&c=${URLEncoder.encode(code, "UTF-8")}"

private val PAIR_CODE = Regex("[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{8}")

private fun serverOrigin(value: String): String? {
    val uri = parseUri(value) ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    val defaultPort = when (scheme) {
        "http" -> 80
        "https" -> 443
        else -> return null
    }
    val host = uri.host?.lowercase(Locale.ROOT) ?: return null
    if (uri.rawUserInfo != null || uri.port !in -1..65535) return null
    val port = if (uri.port == -1 || uri.port == defaultPort) "" else ":${uri.port}"
    return "$scheme://$host$port"
}

private fun parseUri(value: String): URI? = try {
    URI(value)
} catch (_: URISyntaxException) {
    null
}

private fun formFields(raw: String?): Map<String, String> = buildMap {
    raw?.split('&')?.forEach { field ->
        val separator = field.indexOf('=')
        if (separator >= 0) {
            val key = decode(field.substring(0, separator)) ?: return@forEach
            val value = decode(field.substring(separator + 1)) ?: return@forEach
            put(key, value)
        }
    }
}

// A malformed escape (%GG) is a field we can't read, not a crash.
private fun decode(value: String): String? = try {
    URLDecoder.decode(value, "UTF-8")
} catch (_: IllegalArgumentException) {
    null
}
