package io.github.reeltinee.app.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.api.GuideCategoryPref
import io.github.reeltinee.app.api.Preferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The guide categories editor's state, shared by its two ways in (Settings and the guide) and
 * kept for the signed-in session, so a save still lands after the editor closes. Each change shows
 * at once and is saved in turn, the newest last; a failed save puts back the last list the server
 * took, as the Home rows editor does. [scope] runs on one thread (the main one).
 */
class GuideCategoryEditor(
    private val scope: CoroutineScope,
    private val loadPrefs: suspend () -> Preferences,
    private val loadAll: suspend () -> List<Category>,
    private val save: suspend (List<GuideCategoryPref>?) -> Unit,
    private val onError: (Throwable) -> Unit = {},
) {
    /** Whether the server has guide categories; null until asked (or while it can't be reached). */
    var supported by mutableStateOf<Boolean?>(null)
        private set

    /** Every channel category in the person's order, as the editor shows it; null while loading. */
    var list by mutableStateOf<List<Category>?>(null)
        private set

    /** What went wrong with the last load or save, for the editor to say. */
    var error by mutableStateOf<String?>(null)
        private set

    /** Bumped when a save lands: the guide asks for its categories again. */
    var saved by mutableIntStateOf(0)
        private set

    private var confirmed: List<Category>? = null
    private var changes = 0
    private var pending: Save? = null
    private var worker: Job? = null
    private var checking: Job? = null

    private class Save(val number: Int, val list: List<Category>?)

    /** Asks the server once whether it has guide categories (again after a failed ask). */
    fun checkSupport() {
        if (supported != null || checking?.isActive == true) return
        checking = scope.launch {
            try {
                supported = GuideCategoryOrder.supported(loadPrefs())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            }
        }
    }

    /** The list from the server, as the editor opens; kept as it is while a save is on its way. */
    fun load() {
        if (worker?.isActive == true) return
        error = null
        scope.launch {
            try {
                val fresh = loadAll()
                if (worker?.isActive == true) return@launch
                confirmed = fresh
                list = fresh
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
                if (list == null) error = LOAD_FAILED
            }
        }
    }

    /** Shows [next] and saves it. */
    fun change(next: List<Category>) {
        if (list == null || next == list) return
        list = next
        enqueue(next)
    }

    /** Back to the default: every category shown at once, the server's order once it answers. */
    fun reset() {
        val current = list ?: return
        list = GuideCategoryOrder.allShown(current)
        enqueue(null)
    }

    /**
     * Sort › By name: every category by name, the hidden ones kept hidden; with none hidden, the
     * default (the server's name order) is saved instead of a list.
     */
    fun sortByName() {
        scope.launch {
            if (list == null) {
                try {
                    val fresh = loadAll()
                    confirmed = fresh
                    list = fresh
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onError(e)
                    error = LOAD_FAILED
                    return@launch
                }
            }
            val current = list ?: return@launch
            if (current.none { it.hidden == true }) reset() else change(current.sortedBy { it.name.lowercase() })
        }
    }

    private fun enqueue(next: List<Category>?) {
        changes++
        pending = Save(changes, next)
        error = null
        if (worker?.isActive != true) worker = scope.launch { drain() }
    }

    private suspend fun drain() {
        while (true) {
            val s = pending ?: return
            pending = null
            try {
                save(s.list?.let(GuideCategoryOrder::prefs))
                if (s.list == null) {
                    // Saved: the default order, or (if it can't be read now) every category shown in place.
                    val fresh = try { loadAll() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                    confirmed = fresh ?: confirmed?.let(GuideCategoryOrder::allShown)
                    if (s.number == changes && fresh != null) list = fresh
                } else {
                    confirmed = s.list
                }
                saved++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
                // A newer change is on its way with the whole list: it decides.
                if (s.number == changes) {
                    list = confirmed
                    error = SAVE_FAILED
                }
            }
        }
    }

    companion object {
        const val SAVE_FAILED = "Couldn't save your guide categories. Try again."
        const val LOAD_FAILED = "Couldn't load your guide categories."
    }
}

val LocalGuideCategories = staticCompositionLocalOf<GuideCategoryEditor> { error("no guide categories") }
