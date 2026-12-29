package io.github.reeltinee.app.api

import io.github.reeltinee.app.Pairing
import io.github.reeltinee.app.PinOutcome
import io.github.reeltinee.app.Session
import io.github.reeltinee.app.SessionChanges
import io.github.reeltinee.app.ui.screens.PairingState
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** The profiles endpoints (server/docs/profiles.md) as the client calls them, answered with the contract's fixtures. */
class ProfilesClientTest {
    private val server = MockWebServer()
    private val requests = mutableListOf<RecordedRequest>()
    @Volatile private var profilesOff = false
    private val switching = CompletableDeferred<Unit>()
    @Volatile private var respond: CountDownLatch? = null

    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/profiles-fixtures/$name")).readText()

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val body = request.body?.utf8().orEmpty()
                if (request.url.encodedPath == "/api/v1/profiles/switch") {
                    switching.complete(Unit)
                    respond?.await(5, TimeUnit.SECONDS)
                }
                return when (request.url.encodedPath) {
                    "/api/v1/auth/refresh" -> json(200, """{"access_token":"a-old","refresh_token":"r-old2","expires_in":900}""")
                    "/api/v1/profiles" ->
                        if (profilesOff) json(404, """{"error":{"code":"profiles_off","message":"off"}}""") else json(200, fixture("profiles.json"))
                    "/api/v1/profiles/switch" -> when {
                        body.contains("pr_01JF3QA") && !body.contains("\"pin\"") -> json(403, """{"error":{"code":"pin_required","message":"PIN"}}""")
                        body.contains("\"pin\":\"0000\"") -> json(403, """{"error":{"code":"wrong_pin","message":"Wrong"}}""")
                        else -> json(200, fixture("switch-response.json"))
                    }
                    "/api/v1/profiles/grown-up-pin/verify" ->
                        if (body.contains("4821")) MockResponse.Builder().code(204).build()
                        else json(403, """{"error":{"code":"wrong_pin","message":"Wrong"}}""")
                    "/api/v1/auth/logout" -> MockResponse.Builder().code(204).build()
                    "/api/v1/me" -> json(200, fixture("me-grown-up.json"))
                    else -> json(404, """{"error":{"code":"not_found","message":"no"}}""")
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun client(tokens: TokenStore) = ReeltineeClient(server.url("/"), tokens)

    @Test fun profilesListsTheHousehold() = runBlocking {
        val list = client(TokenStore.Memory("r-old")).profiles()
        assertEquals(3, list.profiles.size)
        assertEquals("pr_01JF3QA", list.activeProfileId)
    }

    @Test fun profilesOffIsA404TheAppReads() = runBlocking {
        profilesOff = true
        try {
            client(TokenStore.Memory("r-old")).profiles()
            fail("expected profiles_off")
        } catch (e: ClientError.Server) {
            assertEquals(404, e.status)
            assertEquals("profiles_off", e.code)
        }
    }

    @Test fun aSwitchStoresTheNewRefreshTokenAndRetiresTheOldClient() = runBlocking {
        val tokens = TokenStore.Memory("r-old")
        val old = client(tokens)
        val fresh = old.switchProfile("pr_01JF3QA", "4821")
        assertEquals("rt_example", tokens.read())
        assertTrue(old.retired)
        assertFalse(old.hasRefreshToken)
        val sent = synchronized(requests) { requests.last { it.url.encodedPath == "/api/v1/profiles/switch" } }
        assertEquals("""{"profile_id":"pr_01JF3QA","pin":"4821"}""", sent.body?.utf8())
        // The next client starts on the switch's access token: no refresh before its first call.
        val next = client(tokens).also { it.prime(fresh.accessToken, fresh.expiresIn) }
        next.me()
        val me = synchronized(requests) { requests.last { it.url.encodedPath == "/api/v1/me" } }
        assertEquals("Bearer at_example", me.headers["Authorization"])
        assertEquals(0, synchronized(requests) { requests.count { it.url.encodedPath == "/api/v1/auth/refresh" && it.body?.utf8()?.contains("rt_example") == true } })
    }

    @Test fun leavingDuringASwitchSignsOutTheReplacementSession() = runBlocking {
        val changes = SessionChanges()
        val tokens = TokenStore.Memory("r-old")
        var active = client(tokens)
        val release = CountDownLatch(1)
        respond = release
        val pick = launch {
            changes.switch {
                active.switchProfile("pr_01JF3QB", null)
                active = client(tokens)
                PinOutcome.Ok
            }
        }
        withTimeout(5_000) { switching.await() }
        try {
            assertTrue(changes.switch { error("second pick started") } is PinOutcome.Failed)
            val leave = async(start = CoroutineStart.UNDISPATCHED) {
                changes.replace { active.signOut() }
            }
            assertFalse(leave.isCompleted)
            // Closing the picker must not cancel adoption of the response.
            pick.cancel()
            release.countDown()
            leave.await()
            pick.join()
        } finally {
            release.countDown()
        }
        val logout = synchronized(requests) { requests.single { it.url.encodedPath == "/api/v1/auth/logout" } }
        assertTrue(logout.body!!.utf8().contains("rt_example"))
        assertEquals(null, tokens.read())
    }

    @Test fun abandoningDiscoverySignsOutOnceButSuccessfulRetryKeepsTheSession() = runBlocking {
        for (retry in listOf(false, true)) {
            val tokens = TokenStore.Memory("r-old")
            val pairing = Pairing(client(tokens), tokens)
            var cleanup: Job? = null
            val state = PairingState { abandoned ->
                check(cleanup == null)
                cleanup = launch { abandoned.client.signOut() }
            }
            state.finish(pairing, Me("member", "example")) { _, _ -> throw Session.ProfileLookupFailed() }
            val pending = requireNotNull(state.approved)
            if (retry) state.finish(pending.first, pending.second) { _, _ -> }
            state.dispose()
            state.dispose()
            cleanup?.join()
            assertEquals(retry, tokens.read() != null)
        }
        assertEquals(1, synchronized(requests) { requests.count { it.url.encodedPath == "/api/v1/auth/logout" } })
    }

    @Test fun leavingDuringDiscoveryReleasesTheUnclaimedApproval() = runBlocking {
        val tokens = TokenStore.Memory("r-old")
        val pairing = Pairing(client(tokens), tokens)
        var dropped = 0
        val state = PairingState { dropped++ }
        val lookup = launch(start = CoroutineStart.UNDISPATCHED) {
            state.finish(pairing, Me("member", "example")) { _, _ -> awaitCancellation() }
        }
        state.dispose()
        lookup.cancel()
        lookup.join()
        assertEquals(1, dropped)
        assertEquals(null, state.approved)
    }

    @Test fun aRefusedSwitchKeepsTheSession() = runBlocking {
        val tokens = TokenStore.Memory("r-old")
        val c = client(tokens)
        for ((pin, code) in listOf(null to "pin_required", "0000" to "wrong_pin")) {
            try {
                c.switchProfile("pr_01JF3QA", pin)
                fail("expected $code")
            } catch (e: ClientError.Server) {
                assertEquals(code, e.code)
            }
        }
        assertFalse(c.retired)
        // The old session's refresh token (rotated once by the first call) is still the one kept.
        assertEquals("r-old2", tokens.read())
    }

    @Test fun aSwitchWithNoPinSendsNone() = runBlocking {
        client(TokenStore.Memory("r-old")).switchProfile("pr_01JF3QB", null)
        val sent = synchronized(requests) { requests.last { it.url.encodedPath == "/api/v1/profiles/switch" } }
        assertEquals("""{"profile_id":"pr_01JF3QB"}""", sent.body?.utf8())
    }

    @Test fun theGrownUpPinCheck() = runBlocking {
        val c = client(TokenStore.Memory("r-old"))
        c.verifyGrownUpPin("4821")
        try {
            c.verifyGrownUpPin("0000")
            fail("expected wrong_pin")
        } catch (e: ClientError.Server) {
            assertEquals("wrong_pin", e.code)
        }
    }

    @Test fun signingOutAKidsProfileSendsTheGrownUpsPin() = runBlocking {
        val tokens = TokenStore.Memory("rt_example")
        client(tokens).signOut(grownUpPin = "4821")
        val sent = synchronized(requests) { requests.last { it.url.encodedPath == "/api/v1/auth/logout" } }
        // The contract's logout-request.json.
        assertEquals(
            ReeltineeClient.json.parseToJsonElement(fixture("logout-request.json")),
            ReeltineeClient.json.parseToJsonElement(sent.body!!.utf8()),
        )
        assertEquals(null, tokens.read())
    }
}
