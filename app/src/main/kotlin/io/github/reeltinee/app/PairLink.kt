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

fun sameServer(a: String, b: String): Boolean {
    val origin = serverOrigin(a) ?: return false
    return origin == serverOrigin(b)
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
            val key = URLDecoder.decode(field.substring(0, separator), "UTF-8")
            val value = URLDecoder.decode(field.substring(separator + 1), "UTF-8")
            put(key, value)
        }
    }
}
