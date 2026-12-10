package io.github.reeltinee.app

import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.TokenStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * One person on this TV: their own Reeltinee account, added with the TV pairing flow.
 * [key] is this TV's own name for the entry (it never changes); [id] is the server's user
 * id, empty until the server has said it (an install from before people, at first launch).
 */
@Serializable
data class Person(
    val key: String,
    val id: String = "",
    val name: String = "",
    val kids: Boolean = false,
    val pinSet: Boolean = false,
    /** The refresh token, sealed; null once the server has ended the sign-in. */
    val token: String? = null,
) {
    val initial: String get() = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    val shownName: String get() = name.ifBlank { "Someone" }
}

/**
 * Seals a refresh token at rest (the Android Keystore); [open] is null for one that no longer
 * opens, and [seal] null when the Keystore fails (the token is then not kept: signed out next start).
 */
interface Sealer {
    fun seal(plain: String): String?
    fun open(sealed: String): String?

    /** Tests and the demo catalog. */
    object None : Sealer {
        override fun seal(plain: String): String? = plain
        override fun open(sealed: String) = sealed
    }
}

/** Where the people list is kept: the app's private preferences, or memory. */
interface KeyValue {
    fun get(key: String): String?
    /** null removes it. */
    fun put(key: String, value: String?)

    class Memory(private val map: MutableMap<String, String> = mutableMapOf()) : KeyValue {
        @Synchronized override fun get(key: String) = map[key]
        @Synchronized override fun put(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }
}

/**
 * The people on this TV, the one watching now, and the "ask who's watching" setting. One
 * refresh token per person, sealed; a client gets only its own person's ([tokens]).
 *
 * An install from before people kept one refresh token under [LEGACY_TOKEN]: it becomes a
 * one-person list, the person watching, with nothing asked.
 */
class ProfileStore(private val kv: KeyValue, private val sealer: Sealer, private val newKey: () -> String = { UUID.randomUUID().toString() }) {
    @Serializable
    private data class Saved(val people: List<Person> = emptyList(), val current: String? = null, val askOnLaunch: Boolean = false)

    private var saved: Saved = load()

    val people: List<Person> @Synchronized get() = saved.people
    val currentKey: String? @Synchronized get() = saved.current
    val current: Person? @Synchronized get() = saved.people.firstOrNull { it.key == saved.current }
    val askOnLaunch: Boolean @Synchronized get() = saved.askOnLaunch

    @Synchronized fun find(key: String?): Person? = saved.people.firstOrNull { it.key == key }

    /** The entry for a server account already on this TV, if any. */
    @Synchronized fun byId(id: String): Person? = if (id.isEmpty()) null else saved.people.firstOrNull { it.id == id }

    @Synchronized fun hasToken(key: String?): Boolean = find(key)?.token != null

    @Synchronized fun select(key: String?) = save(saved.copy(current = key?.takeIf { k -> saved.people.any { it.key == k } }))

    @Synchronized fun setAskOnLaunch(on: Boolean) = save(saved.copy(askOnLaunch = on))

    /** Adds an account just paired, with its refresh token; the entry's key. */
    @Synchronized
    fun add(me: Me, refreshToken: String): String {
        val key = newKey()
        val person = Person(key, me.id, me.shownName, kids = me.kids, pinSet = me.pinSet && !me.kids, token = sealer.seal(refreshToken))
        save(saved.copy(people = saved.people + person))
        return key
    }

    /**
     * What the server says about [key]'s account now. An entry from before people learns its
     * id here; another entry for the same account (added before the id was known) goes.
     */
    @Synchronized
    fun update(key: String, me: Me) {
        val person = find(key) ?: return
        if (me.id.isEmpty()) return
        val updated = person.copy(id = me.id, name = me.shownName, kids = me.kids, pinSet = me.pinSet && !me.kids)
        save(saved.copy(people = saved.people.mapNotNull { p ->
            when {
                p.key == key -> updated
                p.id == me.id -> null
                else -> p
            }
        }))
    }

    @Synchronized
    fun setPinSet(key: String, on: Boolean) {
        save(saved.copy(people = saved.people.map { if (it.key == key) it.copy(pinSet = on) else it }))
    }

    @Synchronized
    fun remove(key: String) {
        save(saved.copy(people = saved.people.filterNot { it.key == key }, current = saved.current.takeIf { it != key }))
    }

    @Synchronized fun clear() = save(Saved(askOnLaunch = saved.askOnLaunch))

    /** [key]'s refresh token, for that person's client only. Rotations write back here. */
    fun tokens(key: String): TokenStore = object : TokenStore {
        override fun read(): String? = synchronized(this@ProfileStore) { find(key)?.token }?.let(sealer::open)
        override fun write(token: String?) {
            val sealed = token?.let(sealer::seal)
            synchronized(this@ProfileStore) {
                if (find(key) == null) return
                save(saved.copy(people = saved.people.map { if (it.key == key) it.copy(token = sealed) else it }))
            }
        }
    }

    private fun save(next: Saved) {
        saved = next
        kv.put(PEOPLE, json.encodeToString(Saved.serializer(), next))
    }

    private fun load(): Saved {
        kv.get(PEOPLE)?.let { text -> runCatching { json.decodeFromString(Saved.serializer(), text) }.getOrNull()?.let { return it } }
        // An install from before people: its one token becomes a one-person list.
        val legacy = kv.get(LEGACY_TOKEN) ?: return Saved()
        val key = newKey()
        val migrated = Saved(people = listOf(Person(key, token = legacy)), current = key)
        save(migrated)
        kv.put(LEGACY_TOKEN, null)
        return migrated
    }

    companion object {
        const val PEOPLE = "people"
        /** The one refresh token an install from before people kept (sealed the same way). */
        const val LEGACY_TOKEN = "refresh_token"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    }
}

/** When the app opens with people on this TV: straight into Home, or "Who's watching?" first. */
object LaunchRule {
    /**
     * The person "Who's watching?" opens focused on, or null to open straight into Home as
     * the last person. It's asked when the setting says so, or when the last person has a PIN
     * (picking up the remote mustn't get anyone into their account). Nobody on the TV: sign-in.
     */
    fun pickerFocus(people: List<Person>, currentKey: String?, askOnLaunch: Boolean): String? {
        if (people.isEmpty()) return null
        val last = people.firstOrNull { it.key == currentKey && it.token != null } ?: return people.first().key
        if (askOnLaunch) return last.key
        if (last.pinSet && !last.kids) return last.key
        return null
    }
}

/** What a PIN check or change came to, from the server's answer. */
sealed interface PinOutcome {
    data object Ok : PinOutcome
    data object Wrong : PinOutcome
    data class TooMany(val minutes: Long) : PinOutcome
    data object KidsNoPin : PinOutcome
    data object Unsupported : PinOutcome
    data object SignedOut : PinOutcome
    data class Failed(val reason: String) : PinOutcome

    companion object {
        fun from(error: Throwable?): PinOutcome = when (error) {
            null -> Ok
            is ClientError.SignedOut -> SignedOut
            is ClientError.Busy -> if (error.status == 429) TooMany(((error.retryAfterSeconds + 59) / 60).coerceAtLeast(1)) else Failed(error.message ?: FAILED)
            is ClientError.Server -> when {
                error.code == "wrong_pin" -> Wrong
                error.code == "kids_no_pin" -> KidsNoPin
                error.status == 404 -> Unsupported
                else -> Failed(error.message ?: FAILED)
            }
            else -> Failed(FAILED)
        }

        private const val FAILED = "Couldn't reach your server. Try again."
    }

    /** What the keypad says, or null when it's right. */
    val message: String?
        get() = when (this) {
            Ok -> null
            Wrong -> "Wrong PIN."
            is TooMany -> "Too many tries. Try again in $minutes ${if (minutes == 1L) "minute" else "minutes"}."
            KidsNoPin -> "A kids profile can't have a PIN."
            Unsupported -> "Your server doesn't have PINs yet. Update Reeltinee on the server to use them."
            SignedOut -> "This person's sign-in has ended. Remove them, then add them again."
            is Failed -> reason
        }
}

/** Avatar colors: from the brand, each with [AVATAR_TEXT] on it at 4.5:1 or more (WCAG AA). */
object AvatarPalette {
    val colors: List<Long> = listOf(0xFFF6B347, 0xFFE9705C, 0xFF5FB3AE, 0xFFE7C9A9, 0xFFF49A85, 0xFF9DC08B)
    const val AVATAR_TEXT: Long = 0xFF102B2D

    /** The same person always gets the same color, from their user id. */
    fun colorFor(person: Person): Long {
        val seed = person.id.ifEmpty { person.key }
        return colors[Math.floorMod(seed.hashCode(), colors.size)]
    }
}

/** WCAG 2 contrast between two opaque ARGB colors. */
fun contrast(a: Long, b: Long): Double {
    fun lum(c: Long): Double {
        fun ch(v: Long): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch((c shr 16) and 0xFF) + 0.7152 * ch((c shr 8) and 0xFF) + 0.0722 * ch(c and 0xFF)
    }
    val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
    return (hi + 0.05) / (lo + 0.05)
}
