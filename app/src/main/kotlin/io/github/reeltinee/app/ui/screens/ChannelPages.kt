package io.github.reeltinee.app.ui.screens

import io.github.reeltinee.app.api.Channel

/** Publish usable pages immediately. A broken cursor must not loop or look like a complete list. */
internal suspend fun channelPages(
    fetch: suspend (String?) -> Pair<List<Channel>, String?>,
    publish: (List<Channel>) -> Unit,
) {
    val channels = linkedMapOf<String, Channel>()
    val seen = mutableSetOf<String>()
    var cursor: String? = null
    do {
        val (page, next) = fetch(cursor)
        for (channel in page) channels.putIfAbsent(channel.ref, channel)
        publish(channels.values.toList())
        cursor = next?.takeIf { it.isNotBlank() }
        check(cursor == null || seen.add(cursor)) { "The channel list repeated a page." }
    } while (cursor != null)
}
