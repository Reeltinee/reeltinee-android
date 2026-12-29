package io.github.reeltinee.app

import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.HouseholdProfile
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.ProfileList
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
    /** A household profile's avatar preset (server/docs/profiles.md), or null for initials. */
    val avatar: String? = null,
    /** A household profile's color for initials, a preset color id. */
    val color: String? = null,
) {
    val initial: String get() = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    val shownName: String get() = name.ifBlank { "Someone" }
}

/** A household profile as this TV lists it: [Person.key] and [Person.id] are the profile id. */
fun HouseholdProfile.toPerson(): Person =
    Person(id, id, name, kids = kids, pinSet = pinSet && !kids, avatar = avatar, color = color)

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
    private data class Saved(
        val people: List<Person> = emptyList(),
        val current: String? = null,
        val askOnLaunch: Boolean = false,
        /** Ask "Who's watching?" after about four hours idle (off by default). */
        val askAfterIdle: Boolean = false,
        /** With household profiles: the TV's one sign-in and the profiles it may switch to ([people] is then empty). */
        val household: HouseholdSaved? = null,
    )

    /**
     * The household's one sign-in on this TV (server/docs/profiles.md): its sealed refresh
     * token, the profiles from `GET /profiles` (as [Person], keyed by profile id), the active one
     * and the TV's grant ("household" or "kids").
     */
    @Serializable
    data class HouseholdSaved(
        val token: String? = null,
        val profiles: List<Person> = emptyList(),
        val active: String? = null,
        val grant: String? = null,
        val kidsPinExempt: Boolean = false,
    )

    private var saved: Saved = load()

    /** Whether this TV holds one household sign-in with profiles, not one sign-in per person. */
    val isHousehold: Boolean @Synchronized get() = saved.household != null

    /** The TV's grant with profiles: "kids" lists only the kids profiles. */
    val kidsPinExempt: Boolean @Synchronized get() = saved.household?.kidsPinExempt == true
    val grant: String? @Synchronized get() = saved.household?.grant

    /** The people on this TV; with profiles, the household's profiles, each signed in while the household is. */
    val people: List<Person> @Synchronized get() = saved.household?.let { h -> h.profiles.map { it.copy(token = h.token) } } ?: saved.people
    val currentKey: String? @Synchronized get() = saved.household?.let { it.active } ?: saved.current
    val current: Person? @Synchronized get() = people.firstOrNull { it.key == currentKey }
    val askOnLaunch: Boolean @Synchronized get() = saved.askOnLaunch
    val askAfterIdle: Boolean @Synchronized get() = saved.askAfterIdle

    @Synchronized fun find(key: String?): Person? = people.firstOrNull { it.key == key }

    /** The entry for a server account already on this TV, if any. */
    @Synchronized fun byId(id: String): Person? = if (id.isEmpty() || saved.household != null) null else saved.people.firstOrNull { it.id == id }

    @Synchronized fun hasToken(key: String?): Boolean = find(key)?.token != null

    @Synchronized fun select(key: String?) {
        val h = saved.household
        if (h != null) {
            // With profiles the active profile is the server's: only a switch changes it ([setActive]).
            return
        }
        save(saved.copy(current = key?.takeIf { k -> saved.people.any { it.key == k } }))
    }

    /**
     * A household sign-in just made (a pairing approved on a server with profiles): it replaces
     * every per-person sign-in on this TV, which the caller has signed out.
     */
    @Synchronized
    fun startHousehold(refreshToken: String, list: ProfileList) {
        val h = HouseholdSaved(sealer.seal(refreshToken), list.profiles.map { it.toPerson() }, list.activeProfileId, list.grant, list.kidsPinExempt)
        save(saved.copy(people = emptyList(), current = null, household = h))
    }

    /** What `GET /profiles` says now: the profiles, the active one, the grant. */
    @Synchronized
    fun setProfiles(list: ProfileList) {
        val h = saved.household ?: return
        save(saved.copy(household = h.copy(profiles = list.profiles.map { it.toPerson() }, active = list.activeProfileId ?: h.active, grant = list.grant ?: h.grant, kidsPinExempt = list.kidsPinExempt)))
    }

    /** The session switched to profile [id] ([profile]: what the switch's `/me` said about it). */
    @Synchronized
    fun setActive(id: String, profile: HouseholdProfile? = null, exempt: Boolean? = null) {
        val h = saved.household ?: return
        val profiles = if (profile == null) h.profiles else h.profiles.map { if (it.key == profile.id) profile.toPerson() else it }
        save(saved.copy(household = h.copy(profiles = profiles, active = id, kidsPinExempt = exempt ?: (h.active == id && h.kidsPinExempt))))
    }

    /**
     * The server turned profiles off again (404 `profiles_off`): the household's sign-in is one
     * login's session as before, so it becomes a one-person list.
     */
    @Synchronized
    fun endHousehold(me: Me) {
        val h = saved.household ?: return
        val key = newKey()
        val person = Person(key, me.id, me.shownName, kids = me.kids, pinSet = me.pinSet && !me.kids, token = h.token)
        save(saved.copy(people = listOf(person), current = key, household = null))
    }

    @Synchronized fun setAskOnLaunch(on: Boolean) = save(saved.copy(askOnLaunch = on))

    @Synchronized fun setAskAfterIdle(on: Boolean) = save(saved.copy(askAfterIdle = on))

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
        saved.household?.let { h ->
            save(saved.copy(household = h.copy(profiles = h.profiles.map { if (it.key == key) it.copy(pinSet = on && !it.kids) else it })))
            return
        }
        save(saved.copy(people = saved.people.map { if (it.key == key) it.copy(pinSet = on) else it }))
    }

    @Synchronized
    fun remove(key: String) {
        save(saved.copy(people = saved.people.filterNot { it.key == key }, current = saved.current.takeIf { it != key }))
    }

    @Synchronized fun clear() = save(Saved(askOnLaunch = saved.askOnLaunch, askAfterIdle = saved.askAfterIdle))

    /** The household's one refresh token: every profile's client uses it. Rotations and switches write back here. */
    fun householdTokens(): TokenStore = object : TokenStore {
        override fun read(): String? = synchronized(this@ProfileStore) { saved.household?.token }?.let(sealer::open)
        override fun write(token: String?) {
            val sealed = token?.let(sealer::seal)
            synchronized(this@ProfileStore) {
                val h = saved.household ?: return
                save(saved.copy(household = h.copy(token = sealed)))
            }
        }
    }

    /** [key]'s refresh token, for that person's client only. Rotations write back here. With profiles, the household's. */
    fun tokens(key: String): TokenStore = if (isHousehold) householdTokens() else object : TokenStore {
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

/**
 * The kids lock (any grown-up's PIN opens it). On a Kids
 * profile, Settings, Add person and leaving the profile ask for a grown-up's PIN: any grown-up on
 * this TV picks themself and types their own PIN, checked by the server with their own sign-in.
 * Kids see the same screens otherwise.
 */
object KidsLock {
    /** The grown-ups on this TV still signed in: who can open the lock. */
    fun grownUps(people: List<Person>): List<Person> = people.filter { !it.kids && it.token != null }

    /**
     * Whether [current] watching keeps Settings, Add person and switching behind a grown-up's PIN.
     * A TV with no grown-up on it has nobody to ask and nothing of a grown-up's to keep: open.
     */
    fun locked(people: List<Person>, current: Person?): Boolean = current?.kids == true && grownUps(people).isNotEmpty()

    /**
     * A Kids profile is on this TV and no grown-up on it has a PIN: the lock can't be opened
     * until a grown-up sets one, and "Who's watching?" says so.
     */
    fun needsPin(people: List<Person>): Boolean = people.any { it.kids } && grownUps(people).isNotEmpty() && grownUps(people).none { it.pinSet }

    /** Whether [person] turning off their PIN would leave this TV's Kids profiles with no grown-up PIN to open the lock. */
    fun lastPin(people: List<Person>, person: Person): Boolean =
        people.any { it.kids } && !person.kids && person.pinSet && grownUps(people).none { it.pinSet && it.key != person.key }

    /**
     * What switching from [current] to [target] asks first. A grown-up with a PIN is asked for it
     * even when they're the one watching: that's "Who's watching?" at launch, which opens for
     * their PIN (LaunchRule), and picking them mustn't let anyone with the remote in.
     */
    fun switching(people: List<Person>, current: Person?, target: Person): Switch = when {
        target.key == current?.key -> if (!target.kids && target.pinSet) Switch.TheirPin else Switch.Straight
        locked(people, current) -> if (!target.kids && target.pinSet) Switch.TheirPin else Switch.GrownUp
        target.kids || !target.pinSet -> Switch.Straight
        else -> Switch.TheirPin
    }

    enum class Switch {
        /** Straight in. */
        Straight,
        /** The person's own PIN (a grown-up's own PIN opens the kids lock too). */
        TheirPin,
        /** Any grown-up's PIN first: leaving a Kids profile for another kid, or a grown-up with no PIN. */
        GrownUp,
    }
}

/**
 * The kids lock with household profiles (server/docs/profiles.md, "The kids lock"): the server
 * checks every PIN. Only the server knows whether the full household has a grown-up.
 * The profiles listed on a TV can be limited by its grant.
 */
object HouseholdLock {
    /** Whether [current] watching keeps Settings, Add profile, signing out and leaving behind a grown-up's PIN. */
    fun locked(current: Person?, exempt: Boolean): Boolean = current?.kids == true && !exempt

    /** What switching from [current] to [target] asks first (the switch's rules 1 to 3). */
    fun switching(current: Person?, target: Person, grant: String?, exempt: Boolean): KidsLock.Switch = when {
        // Choosing the active profile is no switch, but a grown-up's PIN is still asked at "Who's watching?".
        !target.kids && target.pinSet -> KidsLock.Switch.TheirPin
        target.key == current?.key -> KidsLock.Switch.Straight
        // Between kids on a kids-grant TV: none.
        grant == KIDS_GRANT && target.kids -> KidsLock.Switch.Straight
        locked(current, exempt) -> KidsLock.Switch.GrownUp
        else -> KidsLock.Switch.Straight
    }

    /** A kids-grant TV: it sees only the kids profiles. */
    const val KIDS_GRANT = "kids"
}

/** "Who's watching?" again after the TV sat idle (an off-by-default setting). */
object IdleRule {
    const val IDLE_MS: Long = 4 * 60 * 60 * 1000L

    /** Whether the app should ask now: the setting is on, more than one person is on this TV, and nothing was pressed for [IDLE_MS]. */
    fun shouldAsk(askAfterIdle: Boolean, people: Int, lastActiveMs: Long, nowMs: Long): Boolean =
        askAfterIdle && people > 1 && lastActiveMs > 0 && nowMs - lastActiveMs >= IDLE_MS
}

/** What a PIN check or change came to, from the server's answer. */
sealed interface PinOutcome {
    data object Ok : PinOutcome
    data object Wrong : PinOutcome
    data class TooMany(val minutes: Long) : PinOutcome
    data object KidsNoPin : PinOutcome
    data object LastGrownUpPin : PinOutcome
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
                error.code == "pin_required" || error.code == "grown_up_pin_required" -> Wrong
                error.code == "last_grown_up_pin" -> LastGrownUpPin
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
            LastGrownUpPin -> "This is the last grown-up PIN, and there's a Kids profile: it's what a kid needs a grown-up for."
            Unsupported -> "Your server doesn't have PINs yet. Update Reeltinee on the server to use them."
            SignedOut -> "This person's sign-in has ended. Remove them, then add them again."
            is Failed -> reason
        }
}

/** Avatar colors: from the brand, each with [AVATAR_TEXT] on it at 4.5:1 or more (WCAG AA). */
object AvatarPalette {
    val colors: List<Long> = listOf(0xFFF6B347, 0xFFE9705C, 0xFF5FB3AE, 0xFFE7C9A9, 0xFFF49A85, 0xFF9DC08B)
    const val AVATAR_TEXT: Long = 0xFF102B2D

    /**
     * A household profile's colors, shared with the web and Apple apps (web/src/brand/avatars.json),
     * with [PROFILE_TEXT] on them for initials; an id this app doesn't know is gray.
     */
    val presets: Map<String, Long> = linkedMapOf(
        "red" to 0xFFC8473A, "orange" to 0xFFD26721, "amber" to 0xFFAE7C17, "green" to 0xFF4C8C4A, "teal" to 0xFF0E7C7B,
        "blue" to 0xFF3569A8, "indigo" to 0xFF4B4F9E, "purple" to 0xFF7A4A8C, "pink" to 0xFFC9587F, "gray" to 0xFF6B7A7B,
    )

    /** Initials on a household profile's color (avatars.json `initials_text`). */
    const val PROFILE_TEXT: Long = 0xFFF7E9DB

    /** The initials' color on [person]'s circle. */
    fun textFor(person: Person): Long = if (person.color != null) PROFILE_TEXT else AVATAR_TEXT

    /** The same person always gets the same color: a profile's own, else from their user id. */
    fun colorFor(person: Person): Long {
        person.color?.let { return presets[it] ?: presets.getValue("gray") }
        val seed = person.id.ifEmpty { person.key }
        return colors[Math.floorMod(seed.hashCode(), colors.size)]
    }
}

/**
 * A household profile's avatar presets (server/docs/profiles.md): the shared art (the server
 * repository's web/public/avatars, listed in web/src/brand/avatars.json) as vector drawables,
 * res/drawable/avatar_<id>.xml, made by tools/avatars-from-web.py. An id this app doesn't know
 * draws initials.
 */
object AvatarPresets {
    val ids: List<String> = listOf("fox", "owl", "bear", "cat", "dog", "panda", "rabbit", "penguin", "lion", "frog", "whale", "robot")

    /** The preset to draw for [person], or null for initials. */
    fun presetFor(person: Person): String? = person.avatar?.takeIf { it in ids }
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
