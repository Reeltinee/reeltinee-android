package io.github.reeltinee.app.ui.screens

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Saves of one whole setting (a Home row order, a choice), one at a time and newest wins: a save
 * asked for while another is under way waits for it, a save overtaken by a newer one is not sent
 * (the newer one carries the whole value), and only the newest save's failure puts back the last
 * value the server took, so an older failure can't undo a newer choice.
 */
class LatestSave<T>(initial: T) {
    private val lock = Mutex()
    private var asked = 0

    /** The last value the server took (or the one it started with). */
    var confirmed: T = initial
        private set

    /** A new value read from the server: what a failure goes back to. */
    fun reset(value: T) {
        confirmed = value
    }

    /** Numbers a save in the order asked; call it as the value is shown, before [send]. */
    fun ask(): Int = ++asked

    /**
     * Sends [value] for save [n] unless a newer save was asked meanwhile. Returns the value to show
     * after a failure of the newest save, else null. [failed] hears every failure (a lost sign-in).
     */
    suspend fun send(n: Int, value: T, failed: (Exception) -> Unit = {}, put: suspend (T) -> Unit): T? = lock.withLock {
        if (n != asked) return@withLock null
        try {
            put(value)
            confirmed = value
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(e)
            if (n == asked) confirmed else null
        }
    }
}
