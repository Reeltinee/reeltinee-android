package io.github.reeltinee.app

import io.github.reeltinee.app.api.DvrInfo
import io.github.reeltinee.app.ui.screens.dvrFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The kids lock (reeltinee-android issue 92; owner, 2026-12-11: "Any grown-up's PIN, now"). */
class KidsLockTest {
    private fun person(key: String, pin: Boolean = false, kids: Boolean = false, token: String? = "t") =
        Person(key, "id-$key", key, kids = kids, pinSet = pin, token = token)

    private val morgan = person("morgan", pin = true)
    private val alex = person("alex")
    private val sam = person("sam", kids = true)
    private val june = person("june", kids = true)
    private val tv = listOf(morgan, alex, sam, june)

    @Test fun aKidsProfileWithAGrownUpHereIsLocked() {
        assertTrue(KidsLock.locked(tv, sam))
        assertFalse(KidsLock.locked(tv, morgan))
        assertFalse(KidsLock.locked(tv, null))
    }

    @Test fun aTvWithOnlyKidsHasNobodyToAskAndIsOpen() {
        assertFalse(KidsLock.locked(listOf(sam, june), sam))
        // A grown-up whose sign-in ended can't open it either.
        assertFalse(KidsLock.locked(listOf(sam, morgan.copy(token = null)), sam))
    }

    @Test fun grownUpsAreTheSignedInNonKids() {
        assertEquals(listOf(morgan, alex), KidsLock.grownUps(tv + person("gone", token = null)))
    }

    @Test fun leavingKidsForAGrownUpWithAPinAsksTheirOwnPin() {
        assertEquals(KidsLock.Switch.TheirPin, KidsLock.switching(tv, sam, morgan))
    }

    @Test fun leavingKidsForAGrownUpWithNoPinAsksAGrownUp() {
        assertEquals(KidsLock.Switch.GrownUp, KidsLock.switching(tv, sam, alex))
    }

    @Test fun leavingKidsForAnotherKidAsksAGrownUp() {
        assertEquals(KidsLock.Switch.GrownUp, KidsLock.switching(tv, sam, june))
    }

    @Test fun stayingOnTheSameKidsProfileAsksNothing() {
        assertEquals(KidsLock.Switch.Straight, KidsLock.switching(tv, sam, sam))
    }

    @Test fun pickingTheGrownUpWithAPinWhoIsWatchingAsksTheirPin() {
        // "Who's watching?" at launch opens because Morgan has a PIN: choosing Morgan asks it.
        assertEquals(KidsLock.Switch.TheirPin, KidsLock.switching(tv, morgan, morgan))
        assertEquals(KidsLock.Switch.TheirPin, KidsLock.switching(listOf(morgan), morgan, morgan))
        // Without a PIN there's nothing to ask.
        assertEquals(KidsLock.Switch.Straight, KidsLock.switching(tv, alex, alex))
    }

    @Test fun aGrownUpSwitchesAsBefore() {
        assertEquals(KidsLock.Switch.Straight, KidsLock.switching(tv, morgan, sam))
        assertEquals(KidsLock.Switch.Straight, KidsLock.switching(tv, morgan, alex))
        assertEquals(KidsLock.Switch.TheirPin, KidsLock.switching(tv, alex, morgan))
        assertEquals(KidsLock.Switch.TheirPin, KidsLock.switching(tv, null, morgan))
    }

    @Test fun kidsWithNoGrownUpPinNeedOne() {
        assertTrue(KidsLock.needsPin(listOf(alex, sam)))
        assertFalse(KidsLock.needsPin(tv))
        assertFalse(KidsLock.needsPin(listOf(alex, morgan.copy(pinSet = false))))
        assertFalse(KidsLock.needsPin(listOf(sam)))
    }

    @Test fun theLastGrownUpPinStaysWhileKidsAreHere() {
        assertTrue(KidsLock.lastPin(tv, morgan))
        assertFalse(KidsLock.lastPin(tv + person("dana", pin = true), morgan))
        assertFalse(KidsLock.lastPin(listOf(morgan, alex), morgan))
    }

    @Test fun kidsRecordNothing() {
        val dvr = DvrInfo(enabled = true, canRecord = true, series = true, stop = true)
        val kids = dvrFor(dvr, kids = true)
        assertTrue(kids.enabled)
        assertFalse(kids.canRecord)
        assertFalse(kids.series)
        assertFalse(kids.stop)
        assertEquals(dvr, dvrFor(dvr, kids = false))
    }
}

class IdleRuleTest {
    private val start = 1_000_000L
    private val later = start + IdleRule.IDLE_MS

    @Test fun asksAfterFourHoursWithTheSettingOn() {
        assertTrue(IdleRule.shouldAsk(true, people = 2, lastActiveMs = start, nowMs = later))
    }

    @Test fun offByDefaultNeverAsks() {
        assertFalse(IdleRule.shouldAsk(false, people = 2, lastActiveMs = start, nowMs = later))
    }

    @Test fun onePersonIsNeverAsked() {
        assertFalse(IdleRule.shouldAsk(true, people = 1, lastActiveMs = start, nowMs = later))
    }

    @Test fun lessThanFourHoursDoesNotAsk() {
        assertFalse(IdleRule.shouldAsk(true, people = 3, lastActiveMs = start, nowMs = later - 1))
    }

    @Test fun nothingPressedYetDoesNotAsk() {
        assertFalse(IdleRule.shouldAsk(true, people = 3, lastActiveMs = 0, nowMs = later))
    }

    @Test fun theSettingSurvivesARestartAndSignOut() {
        val kv = KeyValue.Memory()
        val store = ProfileStore(kv, Sealer.None)
        assertFalse(store.askAfterIdle)
        store.setAskAfterIdle(true)
        assertTrue(ProfileStore(kv, Sealer.None).askAfterIdle)
        store.clear()
        assertTrue(ProfileStore(kv, Sealer.None).askAfterIdle)
    }
}
