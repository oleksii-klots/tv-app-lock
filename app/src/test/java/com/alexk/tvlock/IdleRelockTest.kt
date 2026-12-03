package com.alexk.tvlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contract of the idle relock rule, straight from the `relock-on-sleep` spec:
 * a dream start clears immediately, 60 s of screen-off clears, 59 s keeps,
 * one clear per episode, and no clear without a positive measured idle signal.
 */
class IdleRelockTest {

    private val t0 = 1_000_000L // elapsedRealtime origin, arbitrary

    @Test
    fun fiftyNineSecondsKeepsGrace() {
        val state = IdleRelock.onScreenOff(t0)
        val tick = IdleRelock.onTickOff(state, t0 + 59_000L)
        assertEquals(IdleRelock.Verdict.NONE, tick.verdict)
        assertEquals(IdleRelock.State(t0, cleared = false), tick.state)

        val wake = IdleRelock.resolveOnWake(state, t0 + 59_000L)
        assertEquals(IdleRelock.Verdict.KEEP, wake.verdict)
        assertEquals(59_000L, wake.idleMs)
        assertEquals(IdleRelock.State(), wake.state)
    }

    @Test
    fun sixtySecondsClearsGrace() {
        val state = IdleRelock.onScreenOff(t0)
        val tick = IdleRelock.onTickOff(state, t0 + IdleRelock.IDLE_CLEAR_MS)
        assertEquals(IdleRelock.Verdict.CLEAR, tick.verdict)
        assertEquals(60_000L, tick.idleMs)

        val wake = IdleRelock.resolveOnWake(state, t0 + 61_000L)
        assertEquals(IdleRelock.Verdict.CLEAR, wake.verdict)
        assertEquals(61_000L, wake.idleMs)
    }

    @Test
    fun dreamStartClearsImmediately() {
        val decision = IdleRelock.onDreamStart()
        assertEquals(IdleRelock.Verdict.CLEAR, decision.verdict)
        assertEquals(IdleRelock.State(), decision.state)
    }

    @Test
    fun oneClearPerEpisode() {
        val state = IdleRelock.onScreenOff(t0)
        val first = IdleRelock.onTickOff(state, t0 + 60_000L)
        assertEquals(IdleRelock.Verdict.CLEAR, first.verdict)
        // the same episode keeps being evaluated every 120 ms for the whole night
        val second = IdleRelock.onTickOff(first.state, t0 + 120_000L)
        assertEquals(IdleRelock.Verdict.NONE, second.verdict)
        val third = IdleRelock.onTickOff(second.state, t0 + 8 * 3600_000L)
        assertEquals(IdleRelock.Verdict.NONE, third.verdict)
        // no second log line on wake either
        assertEquals(IdleRelock.Verdict.NONE, IdleRelock.resolveOnWake(third.state, t0 + 9 * 3600_000L).verdict)
    }

    @Test
    fun untilRebootGraceIsCleared() {
        // grace mode -1 stores Long.MAX_VALUE; idling must still end it
        assertTrue(IdleRelock.endsGrace(Long.MAX_VALUE))
        assertTrue(IdleRelock.endsGrace(t0 + 30 * 60_000L))
        assertFalse("nothing to clear when grace is already closed", IdleRelock.endsGrace(0L))
        assertEquals(
            IdleRelock.Verdict.CLEAR,
            IdleRelock.resolveOnWake(IdleRelock.onScreenOff(t0), t0 + 60_000L).verdict
        )
    }

    @Test
    fun noClearWithoutAPositiveIdleSignal() {
        // never saw ACTION_SCREEN_OFF (registration failed / ROM sends nothing)
        val tick = IdleRelock.onTickOff(IdleRelock.State(), t0 + 10 * 60_000L)
        assertEquals(IdleRelock.Verdict.NONE, tick.verdict)
        assertEquals(IdleRelock.State(), tick.state)

        val wake = IdleRelock.resolveOnWake(IdleRelock.State(), t0 + 10 * 60_000L)
        assertEquals(IdleRelock.Verdict.NONE, wake.verdict)
        assertEquals(0L, wake.idleMs)
    }

    @Test
    fun noClearOnResolveError() {
        // clock went backwards (or the value predates a reboot): no measurement, no clear
        val state = IdleRelock.State(screenOffAt = t0, cleared = false)
        val tick = IdleRelock.onTickOff(state, t0 - 5_000L)
        assertEquals(IdleRelock.Verdict.NONE, tick.verdict)
        assertEquals(IdleRelock.State(), tick.state)

        val wake = IdleRelock.resolveOnWake(state, t0 - 5_000L)
        assertEquals(IdleRelock.Verdict.NONE, wake.verdict)
        assertEquals(IdleRelock.State(), wake.state)
    }

    @Test
    fun aNewEpisodeStartsUncleared() {
        val first = IdleRelock.onTickOff(IdleRelock.onScreenOff(t0), t0 + 60_000L)
        assertEquals(IdleRelock.Verdict.CLEAR, first.verdict)
        val next = IdleRelock.onScreenOff(t0 + 120_000L)
        assertEquals(IdleRelock.State(t0 + 120_000L, cleared = false), next)
        assertEquals(IdleRelock.Verdict.NONE, IdleRelock.onTickOff(next, t0 + 179_000L).verdict)
        assertEquals(IdleRelock.Verdict.CLEAR, IdleRelock.onTickOff(next, t0 + 180_000L).verdict)
    }
}
