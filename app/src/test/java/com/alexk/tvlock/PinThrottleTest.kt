package com.alexk.tvlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contract of the wrong-PIN backoff, straight from the `wrong-pin-backoff` spec:
 * attempts 1–4 are free, the 5th starts 30 s, expiry never resets the counter,
 * every further wrong attempt costs a fresh 30 s, and only success resets.
 */
class PinThrottleTest {

    private val t0 = 1_700_000_000_000L

    /** Feeds [times] wrong attempts starting at [start] 1 s apart; returns the final state. */
    private fun wrongTimes(times: Int, start: Long = t0): List<PinThrottle.WrongResult> {
        var state = PinThrottle.State()
        return (1..times).map { i ->
            val result = PinThrottle.onWrongAttempt(state, start + i * 1_000L)
            state = result.state
            result
        }
    }

    @Test
    fun attemptsOneToFourDoNotStartCooldown() {
        wrongTimes(4).forEach { result ->
            assertFalse("no cooldown before the 5th wrong attempt", result.cooldownStarted)
            assertEquals(0L, result.state.cooldownUntil)
        }
        assertEquals(4, wrongTimes(4).last().state.failedAttempts)
    }

    @Test
    fun fifthWrongAttemptStartsThirtySecondCooldown() {
        val fifth = wrongTimes(5).last()
        assertTrue(fifth.cooldownStarted)
        assertEquals(5, fifth.state.failedAttempts)
        assertEquals(t0 + 5_000L + PinThrottle.COOLDOWN_MS, fifth.state.cooldownUntil)
        assertEquals(30_000L, PinThrottle.COOLDOWN_MS)
    }

    @Test
    fun cooldownExpiryDoesNotResetCounter() {
        val fifth = wrongTimes(5).last().state
        val afterExpiry = fifth.cooldownUntil + 1L
        assertFalse(PinThrottle.isCoolingDown(fifth, afterExpiry))
        assertEquals(0L, PinThrottle.remainingMs(fifth, afterExpiry))
        assertEquals(5, fifth.failedAttempts)
    }

    @Test
    fun sixthWrongAttemptStartsFreshCooldown() {
        val fifth = wrongTimes(5).last().state
        val now = fifth.cooldownUntil + 10_000L // cooldown long expired, one more guess
        val sixth = PinThrottle.onWrongAttempt(fifth, now)
        assertTrue(sixth.cooldownStarted)
        assertEquals(6, sixth.state.failedAttempts)
        assertEquals(now + 30_000L, sixth.state.cooldownUntil)
    }

    @Test
    fun everyFurtherWrongAttemptCostsANewCooldown() {
        var state = wrongTimes(5).last().state
        var now = state.cooldownUntil
        (6..10).forEach { attempt ->
            now += 1_000L
            val result = PinThrottle.onWrongAttempt(state, now)
            state = result.state
            assertTrue("attempt $attempt must re-arm the cooldown", result.cooldownStarted)
            assertEquals(attempt, state.failedAttempts)
            assertEquals(now + 30_000L, state.cooldownUntil)
        }
    }

    @Test
    fun successResetsCounterAndCooldown() {
        val afterCooldown = wrongTimes(7).last().state
        val success = PinThrottle.onSuccess()
        assertEquals(0, success.failedAttempts)
        assertEquals(0L, success.cooldownUntil)
        assertFalse(PinThrottle.isCoolingDown(success, afterCooldown.cooldownUntil))
    }

    @Test
    fun remainingSecondsIsRoundedUpAndClampedAtZero() {
        val state = PinThrottle.State(5, t0 + 30_000L)
        assertEquals(30, PinThrottle.remainingSeconds(state, t0))
        assertEquals(1, PinThrottle.remainingSeconds(state, t0 + 29_500L))
        assertEquals(0, PinThrottle.remainingSeconds(state, t0 + 30_000L))
        assertEquals(0, PinThrottle.remainingSeconds(state, t0 + 40_000L))
    }

    @Test
    fun noCooldownWhenNoCooldownWasStarted() {
        val state = PinThrottle.State(3, 0L)
        assertFalse(PinThrottle.isCoolingDown(state, t0))
        assertEquals(0, PinThrottle.remainingSeconds(state, t0))
    }
}
