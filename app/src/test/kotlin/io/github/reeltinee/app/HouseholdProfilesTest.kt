package io.github.reeltinee.app

import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.ProfileList
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.ServerInfo
import io.github.reeltinee.app.api.Tokens
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Household profiles on Android, against the server contract's
 * fixtures (server/docs/profiles-fixtures, copied into test resources): Sam, a grown-up with a
 * PIN; Alex, a grown-up without one; Mia, a kids profile.
 */
class HouseholdProfilesTest {
    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/profiles-fixtures/$name")) { "no fixture $name" }.readText()

    private inline fun <reified T> decode(name: String): T = ReeltineeClient.json.decodeFromString(fixture(name))

    private val household: ProfileList get() = decode("profiles.json")
    private val kidsGrant: ProfileList get() = decode("profiles-kids-grant.json")

    @Test fun aMissingRouteCannotDowngradeAnApprovedHousehold() = runBlocking {
        var attempts = 0
        val list = discoverHousehold(true) {
            if (++attempts == 1) throw ClientError.Server(404, "http", "Not found")
            kidsGrant
        }
        assertEquals(kidsGrant, list)
        assertNull(discoverHousehold(false) { throw ClientError.Server(404, "http", "Not found") })
        assertNull(discoverHousehold(true) { throw ClientError.Server(404, "profiles_off", "Off") })
    }

    @Test fun aRevokedSignInNeedsANewPairing() = runBlocking {
        var attempts = 0
        val error = runCatching {
            discoverHousehold(true) {
                attempts++
                throw ClientError.SignedOut()
            }
        }.exceptionOrNull()
        assertTrue(error is ClientError.SignedOut)
        assertEquals(1, attempts)
    }

    // The contract's JSON

    @Test fun theCapabilityIsReadFromServer() {
        assertTrue(decode<ServerInfo>("server.json").hasProfiles)
        // An older server leaves capabilities out; a newer one lists [] until profiles are on: today's model.
        assertFalse(ReeltineeClient.json.decodeFromString<ServerInfo>("""{"name":"R","version":"v1.18.0","api_version":"1"}""").hasProfiles)
        assertFalse(ReeltineeClient.json.decodeFromString<ServerInfo>("""{"name":"R","version":"v1.19.0","api_version":"1","capabilities":[]}""").hasProfiles)
        // A capability the app doesn't know is ignored.
        assertFalse(ReeltineeClient.json.decodeFromString<ServerInfo>("""{"name":"R","version":"v1.19.0","api_version":"1","capabilities":["later"]}""").hasProfiles)
    }

    @Test fun theProfileListDecodes() {
        val list = household
        assertEquals("The Rivera household", list.household?.name)
        assertEquals(listOf("Sam", "Alex", "Mia"), list.profiles.map { it.name })
        assertEquals("pr_01JF3QA", list.activeProfileId)
        assertEquals("household", list.grant)
        val mia = list.profiles[2]
        assertTrue(mia.kids)
        assertEquals(10, mia.kidsLimits?.maxAge)
        assertNull(list.profiles[1].avatar)
        assertEquals(listOf("Mia"), kidsGrant.profiles.map { it.name })
        assertEquals("kids", kidsGrant.grant)
    }

    @Test fun meCarriesTheActiveProfileAndPermissions() {
        val kids: Me = decode("me-kids.json")
        assertTrue(kids.kids)
        assertEquals("Mia", kids.profile?.name)
        assertEquals(false, kids.permissions?.record)
        assertEquals(false, kids.permissions?.reportProblems)
        val grownUp: Me = decode("me-grown-up.json")
        assertFalse(grownUp.kids)
        assertEquals(true, grownUp.permissions?.manageProfiles)
    }

    @Test fun theSwitchAnswerIsATokenAnswerWithTheNewMe() {
        val t: Tokens = decode("switch-response.json")
        assertEquals("rt_example", t.refreshToken)
        assertEquals("pr_01JF3QA", t.user?.profile?.id)
    }

    @Test fun aProfileBecomesAPersonKeyedByItsId() {
        val people = household.profiles.map { it.toPerson() }
        assertEquals(listOf("pr_01JF3QA", "pr_01JF3QB", "pr_01JF3QC"), people.map { it.key })
        assertTrue(people[0].pinSet)
        assertTrue(people[2].kids)
        assertFalse(people[2].pinSet)
        assertEquals("owl", people[0].avatar)
        assertEquals("teal", people[0].color)
    }

    // The store

    private fun store(kv: KeyValue = KeyValue.Memory()): ProfileStore {
        var n = 0
        return ProfileStore(kv, Sealer.None) { "k${++n}" }
    }

    @Test fun aHouseholdSignInReplacesEveryPersonAndListsTheProfiles() {
        val s = store()
        s.select(s.add(Me("u1", "morgan", "Morgan", pinSet = true), "r-morgan"))
        s.add(Me("u2", "sam", "Sam", kids = true), "r-sam")
        s.startHousehold("r-household", household)
        assertTrue(s.isHousehold)
        assertEquals(listOf("Sam", "Alex", "Mia"), s.people.map { it.name })
        // Each profile is signed in while the household is.
        assertTrue(s.people.all { it.token != null })
        assertEquals("pr_01JF3QA", s.currentKey)
        assertEquals("Sam", s.current?.name)
        assertEquals("household", s.grant)
        // Every profile's client uses the one household token.
        assertEquals("r-household", s.tokens("pr_01JF3QC").read())
        assertEquals("r-household", s.householdTokens().read())
        // No per-person entry is found by its old user id any more.
        assertNull(s.byId("u1"))
    }

    @Test fun theHouseholdIsKeptAcrossRestarts() {
        val kv = KeyValue.Memory()
        store(kv).startHousehold("r-household", household)
        val again = store(kv)
        assertTrue(again.isHousehold)
        assertEquals("pr_01JF3QA", again.currentKey)
        assertEquals("r-household", again.householdTokens().read())
    }

    @Test fun onlyAnExplicitExemptionSurvivesRestartAndItEndsAtTheNextList() {
        val kv = KeyValue.Memory()
        store(kv).startHousehold("r-child", kidsGrant.copy(grant = "household", kidsPinExempt = true))
        val again = store(kv)
        assertTrue(again.kidsPinExempt)
        again.setProfiles(household)
        assertFalse(again.kidsPinExempt)
    }

    @Test fun aSwitchMovesTheActiveProfileAndTheTokenRotates() {
        val s = store()
        s.startHousehold("r1", household)
        // Only the server's switch moves it: select is a no-op with profiles.
        s.select("pr_01JF3QC")
        assertEquals("pr_01JF3QA", s.currentKey)
        s.householdTokens().write("r2")
        s.setActive("pr_01JF3QC")
        assertEquals("Mia", s.current?.name)
        assertEquals("r2", s.tokens("pr_01JF3QA").read())
    }

    @Test fun signedOutTheHouseholdsProfilesHaveNoToken() {
        val s = store()
        s.startHousehold("r1", household)
        s.householdTokens().write(null)
        assertFalse(s.hasToken("pr_01JF3QA"))
        assertTrue(KidsLock.grownUps(s.people).isEmpty())
        s.clear()
        assertFalse(s.isHousehold)
        assertTrue(s.people.isEmpty())
    }

    @Test fun profilesOffAgainGivesTodaysOnePersonBack() {
        val s = store()
        s.startHousehold("r1", household)
        s.endHousehold(Me("u_01HZ8K", "sam", "Sam Rivera", pinSet = true))
        assertFalse(s.isHousehold)
        assertEquals(listOf("Sam Rivera"), s.people.map { it.name })
        assertEquals(s.people[0].key, s.currentKey)
        // The same sign-in, now the person's own.
        assertEquals("r1", s.tokens(s.people[0].key).read())
    }

    @Test fun aRefreshedListKeepsTheGrantAndUpdatesProfiles() {
        val s = store()
        s.startHousehold("r1", household)
        s.setProfiles(household.copy(profiles = household.profiles.take(2), grant = null))
        assertEquals(listOf("Sam", "Alex"), s.people.map { it.name })
        assertEquals("household", s.grant)
    }

    @Test fun pinSetFollowsTheProfileAndNeverAKidsOne() {
        val s = store()
        s.startHousehold("r1", household)
        s.setPinSet("pr_01JF3QB", true)
        assertTrue(s.find("pr_01JF3QB")!!.pinSet)
        s.setPinSet("pr_01JF3QC", true)
        assertFalse(s.find("pr_01JF3QC")!!.pinSet)
    }

    // The kids lock with profiles (the switch's rules)

    private val sam get() = household.profiles[0].toPerson().copy(token = "t")
    private val alex get() = household.profiles[1].toPerson().copy(token = "t")
    private val mia get() = household.profiles[2].toPerson().copy(token = "t")
    private val leo get() = mia.copy(key = "pr_leo", id = "pr_leo", name = "Leo")

    @Test fun rule1AGrownUpWithAPinTakesTheirOwnPinFromAnywhere() {
        assertEquals(KidsLock.Switch.TheirPin, HouseholdLock.switching(alex, sam, "household", exempt = false))
        assertEquals(KidsLock.Switch.TheirPin, HouseholdLock.switching(mia, sam, "household", exempt = false))
        // "Who's watching?" on the active grown-up with a PIN still asks it (no switch).
        assertEquals(KidsLock.Switch.TheirPin, HouseholdLock.switching(sam, sam, "household", exempt = false))
    }

    @Test fun rule2LeavingKidsTakesAGrownUpsPin() {
        assertEquals(KidsLock.Switch.GrownUp, HouseholdLock.switching(mia, alex, "household", exempt = false))
        assertEquals(KidsLock.Switch.GrownUp, HouseholdLock.switching(mia, leo, "household", exempt = false))
    }

    @Test fun rule2OnAKidsGrantTvKidsSwitchFreely() {
        assertEquals(KidsLock.Switch.Straight, HouseholdLock.switching(mia, leo, "kids", exempt = false))
    }

    @Test fun rule3OtherwiseNoPin() {
        assertEquals(KidsLock.Switch.Straight, HouseholdLock.switching(sam, alex, "household", exempt = false))
        assertEquals(KidsLock.Switch.Straight, HouseholdLock.switching(sam, mia, "household", exempt = false))
        assertEquals(KidsLock.Switch.Straight, HouseholdLock.switching(mia, mia, "household", exempt = false))
    }

    @Test fun onlyTheFullHouseholdExemptionUnlocksKids() {
        assertTrue(HouseholdLock.locked(mia, exempt = false))
        assertFalse(HouseholdLock.locked(sam, exempt = false))
        assertFalse(HouseholdLock.locked(mia, exempt = true))
        assertEquals(KidsLock.Switch.GrownUp, HouseholdLock.switching(mia, leo, "household", exempt = false))
        assertEquals(KidsLock.Switch.Straight, HouseholdLock.switching(mia, leo, "household", exempt = true))
    }

    @Test fun theSwitchResponseCanExplicitlyExemptTheNewViewer() {
        val s = store()
        s.startHousehold("r-child", kidsGrant)
        s.setActive(leo.key, exempt = true)
        assertTrue(s.kidsPinExempt)
        s.setActive(mia.key)
        assertFalse(s.kidsPinExempt)
    }

    // Avatars

    @Test fun sharedColorsCarryTheInitials() {
        // The shared colors (web/src/brand/avatars.json): bold initials at 3:1 or more (WCAG large text).
        for ((id, c) in AvatarPalette.presets) {
            assertTrue("$id: ${contrast(c, AvatarPalette.PROFILE_TEXT)}", contrast(c, AvatarPalette.PROFILE_TEXT) >= 3.0)
        }
        assertEquals(listOf("red", "orange", "amber", "green", "teal", "blue", "indigo", "purple", "pink", "gray"), AvatarPalette.presets.keys.toList())
        assertEquals(AvatarPalette.PROFILE_TEXT, AvatarPalette.textFor(alex))
        // Today's people keep their own palette and text.
        assertEquals(AvatarPalette.AVATAR_TEXT, AvatarPalette.textFor(Person("k", "u1", "Morgan")))
    }

    @Test fun anUnknownColorIsGrayAndAnUnknownAvatarIsInitials() {
        val p = sam.copy(color = "ultraviolet", avatar = "dragon")
        assertEquals(AvatarPalette.presets.getValue("gray"), AvatarPalette.colorFor(p))
        assertNull(AvatarPresets.presetFor(p))
        assertEquals(AvatarPalette.presets.getValue("teal"), AvatarPalette.colorFor(sam))
        assertEquals("owl", AvatarPresets.presetFor(sam))
        assertEquals(
            listOf("fox", "owl", "bear", "cat", "dog", "panda", "rabbit", "penguin", "lion", "frog", "whale", "robot"),
            AvatarPresets.ids,
        )
    }

    /** Every preset has its drawable, made from the shared art by tools/avatars-from-web.py. */
    @Test fun everyPresetHasItsDrawable() {
        val res = java.io.File("src/main/res/drawable")
        for (id in AvatarPresets.ids) assertTrue("avatar_$id.xml", java.io.File(res, "avatar_$id.xml").isFile)
    }

    @Test fun theNewPinCodesReadAsTheKeypadNeeds() {
        assertEquals(PinOutcome.Wrong, PinOutcome.from(io.github.reeltinee.app.api.ClientError.Server(403, "grown_up_pin_required", "x")))
        assertEquals(PinOutcome.LastGrownUpPin, PinOutcome.from(io.github.reeltinee.app.api.ClientError.Server(409, "last_grown_up_pin", "x")))
    }
}
