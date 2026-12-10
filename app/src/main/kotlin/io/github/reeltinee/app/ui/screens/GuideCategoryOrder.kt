package io.github.reeltinee.app.ui.screens

import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.api.GuideCategoryPref
import io.github.reeltinee.app.api.Preferences

/**
 * The person's guide categories (server 1.17.1): which channel categories the guide lists and in
 * what order. The server does the ordering and hiding in GET /api/v1/categories, so the guide needs
 * none of its own; this is the editor's list work, on the list `all=true` gives (every category,
 * in the person's order, each saying whether it is hidden).
 */
object GuideCategoryOrder {
    /** The editor shows a filter field above a list longer than this. */
    const val FILTER_OVER = 12

    /** Whether the server has guide categories: it sends the key, a list (empty until edited). */
    fun supported(prefs: Preferences?): Boolean = prefs?.guideCategories != null

    /** The guide's category once its list is [categories]: still [selected], or All channels (null) when it's gone or hidden. */
    fun fallback(selected: String?, categories: List<Category>): String? =
        selected?.takeIf { id -> categories.any { it.id == id } }

    /** What the server stores: every category, in the list's order, with whether it is hidden. */
    fun prefs(list: List<Category>): List<GuideCategoryPref> = list.map { GuideCategoryPref(it.id, it.hidden == true) }

    /** The categories whose name has [query] in it (any case); every one for a blank query. */
    fun filter(list: List<Category>, query: String): List<Category> {
        val q = query.trim()
        if (q.isEmpty()) return list
        return list.filter { it.name.contains(q, ignoreCase = true) }
    }

    /**
     * [list] with [id] moved by [delta] places (-1 up, 1 down), stopping at the ends. With a
     * filter on, [shown] is what the editor lists: the category trades places with its next shown
     * neighbor, so every press visibly moves it.
     */
    fun move(list: List<Category>, id: String, delta: Int, shown: List<Category> = list): List<Category> {
        val from = list.indexOfFirst { it.id == id }
        val at = shown.indexOfFirst { it.id == id }
        if (from < 0 || at < 0 || delta == 0) return list
        val neighbor = shown.getOrNull(at + delta.coerceIn(-1, 1)) ?: return list
        val to = list.indexOfFirst { it.id == neighbor.id }
        if (to < 0) return list
        return list.toMutableList().also { it.add(to, it.removeAt(from)) }
    }

    /** [list] with [id] first. */
    fun toTop(list: List<Category>, id: String): List<Category> {
        val from = list.indexOfFirst { it.id == id }
        if (from <= 0) return list
        return list.toMutableList().also { it.add(0, it.removeAt(from)) }
    }

    /** [list] with [id] shown or hidden. */
    fun setHidden(list: List<Category>, id: String, hidden: Boolean): List<Category> =
        list.map { if (it.id == id) it.copy(hidden = hidden) else it }

    /** Reset's first answer, before the server's default order comes: the same order, every category shown. */
    fun allShown(list: List<Category>): List<Category> = list.map { if (it.hidden == true) it.copy(hidden = false) else it }

    /** Whether a category's source name is worth showing: the list has more than one source. */
    fun manySources(list: List<Category>): Boolean = list.mapNotNullTo(HashSet()) { it.source?.name }.size > 1
}
