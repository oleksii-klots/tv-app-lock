package com.alexk.tvlock

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Contract of the daily lock-activity tallies, straight from the `lock-activity`
 * spec: wrong PINs add up across both surfaces for the current local day, a
 * correct PIN never clears the count, the count resets when the local day rolls
 * over, and the last unlock is the latest successful launch-gate PIN.
 */
class LockActivityStatsTest {

    private val zone: TimeZone = TimeZone.getTimeZone("UTC")

    /** Epoch millis for a wall-clock instant in the UTC test zone. */
    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        val c = Calendar.getInstance(zone)
        c.clear()
        c.set(year, month - 1, day, hour, minute, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    @Test
    fun emptyStateRendersAsNeverAndZero() {
        val state = LockActivityStats.normalize(
            LockActivityStats.State(), at(2026, 12, 4, 12, 0), zone)
        assertEquals("20261204", state.failedDay)
        assertEquals(0, state.failedToday)
        assertEquals(0L, state.lastUnlock)
    }

    @Test
    fun sameDayWrongAttemptsAddUp() {
        val now = at(2026, 12, 4, 12, 0)
        var state = LockActivityStats.onWrongAttempt(
            LockActivityStats.State(), now, zone)
        state = LockActivityStats.onWrongAttempt(state, now + 1_000L, zone)
        state = LockActivityStats.onWrongAttempt(state, now + 2_000L, zone)
        assertEquals(3, state.failedToday)
    }

    @Test
    fun correctPinDoesNotResetTheDailyCount() {
        val now = at(2026, 12, 4, 12, 0)
        var state = LockActivityStats.State()
        repeat(3) { state = LockActivityStats.onWrongAttempt(state, now, zone) }
        state = LockActivityStats.onLaunchUnlock(state, now + 5_000L, zone)
        assertEquals(3, state.failedToday)
    }

    @Test
    fun midnightRolloverResetsCountOnNormalize() {
        val lateNight = at(2026, 12, 4, 23, 59)
        val afterMidnight = at(2026, 12, 5, 0, 1)
        var state = LockActivityStats.State()
        repeat(3) { state = LockActivityStats.onWrongAttempt(state, lateNight, zone) }
        val rendered = LockActivityStats.normalize(state, afterMidnight, zone)
        assertEquals(0, rendered.failedToday)
        assertEquals("20261205", rendered.failedDay)
    }

    @Test
    fun firstWrongAttemptOfANewDayStartsAtOne() {
        val lateNight = at(2026, 12, 4, 23, 59)
        val afterMidnight = at(2026, 12, 5, 0, 1)
        var state = LockActivityStats.State()
        repeat(3) { state = LockActivityStats.onWrongAttempt(state, lateNight, zone) }
        val firstOfNewDay = LockActivityStats.onWrongAttempt(state, afterMidnight, zone)
        assertEquals(1, firstOfNewDay.failedToday)
        assertEquals("20261205", firstOfNewDay.failedDay)
    }

    @Test
    fun launchUnlockRecordsTheMoment() {
        val now = at(2026, 12, 4, 18, 42)
        val state = LockActivityStats.onLaunchUnlock(
            LockActivityStats.State(), now, zone)
        assertEquals(now, state.lastUnlock)
    }

    @Test
    fun laterLaunchUnlockReplacesTheEarlierOne() {
        val first = at(2026, 12, 4, 18, 42)
        val second = at(2026, 12, 4, 21, 10)
        var state = LockActivityStats.onLaunchUnlock(
            LockActivityStats.State(), first, zone)
        state = LockActivityStats.onLaunchUnlock(state, second, zone)
        assertEquals(second, state.lastUnlock)
    }

    @Test
    fun lastUnlockSurvivesTheDayRollover() {
        val first = at(2026, 12, 4, 18, 42)
        val afterMidnight = at(2026, 12, 5, 0, 1)
        var state = LockActivityStats.onLaunchUnlock(
            LockActivityStats.State(), first, zone)
        state = LockActivityStats.normalize(state, afterMidnight, zone)
        assertEquals(first, state.lastUnlock)
        assertEquals(0, state.failedToday)
    }

    @Test
    fun dayKeyUsesTheInjectedTimeZone() {
        val instant = at(2026, 12, 4, 23, 30)
        assertEquals("20261204", LockActivityStats.dayKey(instant, TimeZone.getTimeZone("UTC")))
        assertEquals("20261205", LockActivityStats.dayKey(instant, TimeZone.getTimeZone("GMT+02:00")))
    }

    @Test
    fun normalizeIsIdempotentWithinTheDay() {
        val now = at(2026, 12, 4, 12, 0)
        var state = LockActivityStats.onWrongAttempt(
            LockActivityStats.State(), now, zone)
        state = LockActivityStats.normalize(state, now + 60_000L, zone)
        assertEquals(1, state.failedToday)
        assertEquals("20261204", state.failedDay)
    }
}
