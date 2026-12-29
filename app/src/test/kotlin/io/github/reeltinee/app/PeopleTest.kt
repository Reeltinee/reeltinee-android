package io.github.reeltinee.app

import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.TokenStore
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A sealer that visibly changes the token, so a test can tell sealed from plain. */
private object Reverse : Sealer {
    override fun seal(plain: String) = "sealed:" + plain.reversed()
    override fun open(sealed: String) = if (sealed.startsWith("sealed:")) sealed.removePrefix("sealed:").reversed() else null
}

private fun keys(): () -> String {
    var n = 0
    return { "k${++n}" }
}

class ProfileStoreTest {
    private val ada = Me("u-ada", "ada", "Ada")
    private val sam = Me("u-sam", "sam", "Sam", kids = true)

    @Test fun aFreshInstallHasNobody() {
        val store = ProfileStore(KeyValue.Memory(), Reverse, keys())
        assertTrue(store.people.isEmpty())
        assertNull(store.current)
        assertFalse(store.askOnLaunch)
    }

    @Test fun eachPersonKeepsTheirOwnSealedToken() {
        val kv = KeyValue.Memory()
        val store = ProfileStore(kv, Reverse, keys())
        val a = store.add(ada, "ra")
        val s = store.add(sam, "rs")
        assertEquals("ra", store.tokens(a).read())
        assertEquals("rs", store.tokens(s).read())
        // Rotations go to that person only.
        store.tokens(a).write("ra2")
        assertEquals("ra2", store.tokens(a).read())
        assertEquals("rs", store.tokens(s).read())
        // At rest the tokens are sealed.
        val saved = kv.get(ProfileStore.PEOPLE)!!
        assertFalse(saved.contains("ra2"))
        assertTrue(saved.contains("sealed:2ar"))
    }

    @Test fun theListSurvivesARestart() {
        val kv = KeyValue.Memory()
        val store = ProfileStore(kv, Reverse, keys())
        val a = store.add(ada, "ra")
        store.add(sam, "rs")
        store.select(a)
        store.setAskOnLaunch(true)
        val again = ProfileStore(kv, Reverse, keys())
        assertEquals(listOf("Ada", "Sam"), again.people.map { it.name })
        assertEquals(a, again.currentKey)
        assertTrue(again.askOnLaunch)
        assertTrue(again.people[1].kids)
        assertEquals("ra", again.tokens(a).read())
    }

    @Test fun aKidsAccountNeverCountsAsHavingAPin() {
        val store = ProfileStore(KeyValue.Memory(), Reverse, keys())
        val k = store.add(sam.copy(pinSet = true), "rs")
        assertFalse(store.find(k)!!.pinSet)
    }

    @Test fun removingTheCurrentPersonLeavesNobodySelected() {
        val store = ProfileStore(KeyValue.Memory(), Reverse, keys())
        val a = store.add(ada, "ra")
        store.select(a)
        store.remove(a)
        assertNull(store.current)
        assertNull(store.tokens(a).read())
        // A late rotation for someone removed writes nothing back.
        store.tokens(a).write("late")
        assertTrue(store.people.isEmpty())
    }

    @Test fun clearKeepsTheSettingButNobody() {
        val store = ProfileStore(KeyValue.Memory(), Reverse, keys())
        store.select(store.add(ada, "ra"))
        store.setAskOnLaunch(true)
        store.clear()
        assertTrue(store.people.isEmpty())
        assertNull(store.currentKey)
        assertTrue(store.askOnLaunch)
    }

    @Test fun anAccountIsFoundByItsServerId() {
        val store = ProfileStore(KeyValue.Memory(), Reverse, keys())
        val a = store.add(ada, "ra")
        assertEquals(a, store.byId("u-ada")?.key)
        assertNull(store.byId(""))
    }

    @Test fun aTokenThatNoLongerOpensReadsAsSignedOut() {
        val kv = KeyValue.Memory()
        val store = ProfileStore(kv, Reverse, keys())
        val a = store.add(ada, "ra")
        val other = ProfileStore(kv, object : Sealer {
            override fun seal(plain: String) = plain
            override fun open(sealed: String): String? = null
        }, keys())
        assertNull(other.tokens(a).read())
    }
}

class MigrationTest {
    @Test fun anInstallWithOneTokenBecomesAOnePersonListWithNothingAsked() {
        val kv = KeyValue.Memory()
        kv.put(ProfileStore.LEGACY_TOKEN, "sealed:dlo")
        val store = ProfileStore(kv, Reverse, keys())
        assertEquals(1, store.people.size)
        val only = store.people.single()
        assertEquals(only.key, store.currentKey)
        // The sealed token moves over as it is, and opens the same way.
        assertEquals("old", store.tokens(only.key).read())
        assertNull(kv.get(ProfileStore.LEGACY_TOKEN))
        assertNull(LaunchRule.pickerFocus(store.people, store.currentKey, store.askOnLaunch))
    }

    @Test fun theMigratedPersonLearnsWhoTheyAreFromTheServer() {
        val kv = KeyValue.Memory()
        kv.put(ProfileStore.LEGACY_TOKEN, "sealed:dlo")
        val store = ProfileStore(kv, Reverse, keys())
        val key = store.currentKey!!
        val tokens = store.tokens(key)
        store.update(key, Me("u-june", "june", "June", pinSet = true))
        val p = store.current!!
        assertEquals("u-june", p.id)
        assertEquals("June", p.name)
        assertTrue(p.pinSet)
        // The client made before it knew still reads the same token.
        assertEquals("old", tokens.read())
    }

    @Test fun theSameAccountAddedBeforeItsIdWasKnownIsNotKeptTwice() {
        val kv = KeyValue.Memory()
        kv.put(ProfileStore.LEGACY_TOKEN, "sealed:dlo")
        val store = ProfileStore(kv, Reverse, keys())
        val key = store.currentKey!!
        store.add(Me("u-june", "june", "June"), "new")
        store.update(key, Me("u-june", "june", "June"))
        assertEquals(listOf(key), store.people.map { it.key })
    }

    @Test fun aSecondLaunchDoesNotMigrateAgain() {
        val kv = KeyValue.Memory()
        kv.put(ProfileStore.LEGACY_TOKEN, "sealed:dlo")
        ProfileStore(kv, Reverse, keys())
        assertEquals(1, ProfileStore(kv, Reverse, keys()).people.size)
    }
}

class LaunchRuleTest {
    private fun person(key: String, pin: Boolean = false, kids: Boolean = false, token: String? = "t") =
        Person(key, "id-$key", key, kids = kids, pinSet = pin, token = token)

    @Test fun nobodyOnTheTvMeansSignIn() {
        assertNull(LaunchRule.pickerFocus(emptyList(), null, askOnLaunch = true))
    }

    @Test fun opensStraightIntoHomeAsTheLastPerson() {
        assertNull(LaunchRule.pickerFocus(listOf(person("a"), person("b", pin = true)), "a", askOnLaunch = false))
    }

    @Test fun theSettingAsksWithTheLastPersonFocused() {
        assertEquals("b", LaunchRule.pickerFocus(listOf(person("a"), person("b")), "b", askOnLaunch = true))
    }

    @Test fun aLastPersonWithAPinIsAlwaysAsked() {
        assertEquals("b", LaunchRule.pickerFocus(listOf(person("a"), person("b", pin = true)), "b", askOnLaunch = false))
    }

    @Test fun aKidsProfileIsNeverAsked() {
        assertNull(LaunchRule.pickerFocus(listOf(person("k", pin = true, kids = true)), "k", askOnLaunch = false))
    }

    @Test fun noLastPersonAsksWithTheFirstFocused() {
        assertEquals("a", LaunchRule.pickerFocus(listOf(person("a"), person("b")), null, askOnLaunch = false))
        assertEquals("a", LaunchRule.pickerFocus(listOf(person("a"), person("b", token = null)), "b", askOnLaunch = false))
    }
}

class PinOutcomeTest {
    @Test fun rightIsOk() {
        assertEquals(PinOutcome.Ok, PinOutcome.from(null))
        assertNull(PinOutcome.Ok.message)
    }

    @Test fun wrongPin() {
        val o = PinOutcome.from(ClientError.Server(403, "wrong_pin", "wrong PIN"))
        assertEquals(PinOutcome.Wrong, o)
        assertEquals("Wrong PIN.", o.message)
    }

    @Test fun tooManyTriesSaysHowManyMinutes() {
        assertEquals("Too many tries. Try again in 5 minutes.", PinOutcome.from(ClientError.Busy(300)).message)
        assertEquals("Too many tries. Try again in 2 minutes.", PinOutcome.from(ClientError.Busy(61)).message)
        assertEquals("Too many tries. Try again in 1 minute.", PinOutcome.from(ClientError.Busy(10)).message)
    }

    @Test fun aRestartingServerIsNotTooManyTries() {
        val o = PinOutcome.from(ClientError.Busy(5, "Your server is restarting. Trying again…", 503))
        assertTrue(o is PinOutcome.Failed)
    }

    @Test fun kidsCantHaveAPin() {
        assertEquals(PinOutcome.KidsNoPin, PinOutcome.from(ClientError.Server(403, "kids_no_pin", "no")))
    }

    @Test fun anOldServerHasNoPins() {
        assertEquals(PinOutcome.Unsupported, PinOutcome.from(ClientError.Server(404, "not_found", "no")))
    }

    @Test fun anEndedSignIn() {
        assertEquals(PinOutcome.SignedOut, PinOutcome.from(ClientError.SignedOut()))
    }

    @Test fun offline() {
        assertTrue(PinOutcome.from(java.io.IOException("down")) is PinOutcome.Failed)
    }
}

class AvatarPaletteTest {
    @Test fun everyAvatarColorPassesAaWithItsDarkText() {
        for (c in AvatarPalette.colors) {
            val ratio = contrast(c, AvatarPalette.AVATAR_TEXT)
            assertTrue("%08X is %.2f:1".format(c, ratio), ratio >= 4.5)
        }
    }

    @Test fun theSamePersonAlwaysGetsTheSameColor() {
        val p = Person("k1", "u-ada", "Ada")
        assertEquals(AvatarPalette.colorFor(p), AvatarPalette.colorFor(p.copy(key = "k2", name = "Ada L")))
    }

    @Test fun differentPeopleSpreadOverThePalette() {
        val used = (1..40).map { AvatarPalette.colorFor(Person("k", "user-$it")) }.toSet()
        assertTrue(used.size >= 4)
    }

    @Test fun pickerAmberAndErrorTextPassOnAllThemes() {
        for (bg in listOf(0xFF17140FL, 0xFF2B2720L, 0xFF102B2DL, 0xFF201521L, 0xFF15484AL, 0xFF36243DL)) {
            assertTrue(contrast(0xFFF6B347, bg) >= 4.5)
            assertTrue(contrast(0xFFF49A85, bg) >= 4.5)
        }
    }
}

class PinClientTest {
    private val server = MockWebServer()
    private val bodies = mutableListOf<String>()

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    private fun start(answer: (RecordedRequest) -> MockResponse): ReeltineeClient {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                if (path == "/api/v1/auth/refresh") return json(200, """{"access_token":"a","refresh_token":"r2","expires_in":900}""")
                synchronized(bodies) { bodies += "${request.method} $path ${request.body?.utf8().orEmpty()}" }
                return answer(request)
            }
        }
        server.start()
        return ReeltineeClient(server.url("/"), TokenStore.Memory("r1"), OkHttpClient())
    }

    @After fun stop() = server.close()

    private fun outcome(block: suspend () -> Unit): PinOutcome =
        PinOutcome.from(runBlocking { runCatching { block() }.exceptionOrNull() })

    @Test fun meReadsKidsAndPin() {
        val c = start { json(200, """{"id":"u1","username":"ada","display_name":"Ada","kids":true,"pin_set":true}""") }
        val me = runBlocking { c.me() }
        assertTrue(me.kids)
        assertTrue(me.pinSet)
        assertEquals("Ada", me.shownName)
    }

    @Test fun anOldServerLeavesPinSetOut() {
        val c = start { json(200, """{"id":"u1","username":"ada"}""") }
        val me = runBlocking { c.me() }
        assertFalse(me.pinSet)
        assertFalse(me.kids)
    }

    @Test fun aRightPinIsOk() {
        val c = start { MockResponse.Builder().code(204).build() }
        assertEquals(PinOutcome.Ok, outcome { c.verifyPin("1234") })
        assertEquals("""POST /api/v1/me/pin/verify {"pin":"1234"}""", bodies.single())
    }

    @Test fun aWrongPin() {
        val c = start { json(403, """{"error":{"code":"wrong_pin","message":"wrong PIN"}}""") }
        assertEquals(PinOutcome.Wrong, outcome { c.verifyPin("0000") })
    }

    @Test fun tooManyTriesReadsRetryAfter() {
        val c = start { json(429, """{"error":{"code":"rate_limited","message":"slow down"}}""").newBuilder().addHeader("Retry-After", "240").build() }
        assertEquals(PinOutcome.TooMany(4), outcome { c.verifyPin("0000") })
    }

    @Test fun aServerBeforePinsHasNoneToCheck() {
        val c = start { json(404, """{"error":{"code":"not_found","message":"No such route."}}""") }
        assertEquals(PinOutcome.Ok, outcome { c.verifyPin("1234") })
    }

    @Test fun turningThePinOffSendsANullPinAndTheCurrentOne() {
        val c = start { MockResponse.Builder().code(204).build() }
        assertEquals(PinOutcome.Ok, outcome { c.setPin(null, "0000") })
        assertEquals("""PUT /api/v1/me/pin {"pin":null,"current_pin":"0000"}""", bodies.single())
    }

    @Test fun settingAFirstPinSendsNoCurrentOne() {
        val c = start { MockResponse.Builder().code(204).build() }
        assertEquals(PinOutcome.Ok, outcome { c.setPin("1234", null) })
        assertEquals("""PUT /api/v1/me/pin {"pin":"1234"}""", bodies.single())
    }

    @Test fun kidsCantSetAPin() {
        val c = start { json(403, """{"error":{"code":"kids_no_pin","message":"kids accounts can't have a PIN"}}""") }
        assertEquals(PinOutcome.KidsNoPin, outcome { c.setPin("1234", null) })
    }
}
