package com.alexk.tvlock

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Daily lock-activity tallies shown on the main screen's activity line.
 *
 * Why: the app already records every wrong PIN and every launch unlock in the
 * file log, but a parent cannot read that log at a glance. This rule object
 * turns those same events into one persisted daily tally plus the time of the
 * last successful launch unlock.
 *
 * Deliberately pure and JVM-testable (like [PinThrottle]): persistence lives in
 * [Prefs] and rendering in [MainActivity]; the day arithmetic lives here.
 * [now] and [TimeZone] are injected so the local-day boundary is testable.
 *
 * Semantics (pinned by the `lock-activity` spec):
 *  - failed tries are scoped to the local calendar day and reset when that day
 *    rolls over, including while the status screen is already open;
 *  - a correct PIN never clears the daily count;
 *  - the last-unlock timestamp is the most recent successful launch-gate PIN
 *    (settings-gate success and the empty-PIN auto-accept do not call this).
 */
object LockActivityStats {

    /**
     * Persisted activity state. [failedDay] is the local `yyyyMMdd` the count
     * belongs to (`""` = nothing recorded yet), [failedToday] the number of
     * wrong PINs on that day, and [lastUnlock] epoch millis of the latest
     * successful launch unlock (`0` = never).
     */
    data class State(
        val failedDay: String = "",
        val failedToday: Int = 0,
        val lastUnlock: Long = 0L
    )

    /** Local calendar-day key for [now] in [zone]. */
    fun dayKey(now: Long, zone: TimeZone): String {
        val format = SimpleDateFormat("yyyyMMdd", Locale.US)
        format.timeZone = zone
        return format.format(Date(now))
    }

    /**
     * Returns [state] with the count zeroed and the day restamped when [now]
     * falls on a different local day. Rendering calls this so a midnight
     * rollover self-corrects without an alarm or a background job.
     */
    fun normalize(state: State, now: Long, zone: TimeZone): State {
        val today = dayKey(now, zone)
        return if (state.failedDay == today) state
        else state.copy(failedDay = today, failedToday = 0)
    }

    /** One wrong PIN on either verification surface. */
    fun onWrongAttempt(state: State, now: Long, zone: TimeZone): State {
        val normalized = normalize(state, now, zone)
        return normalized.copy(failedToday = normalized.failedToday + 1)
    }

    /** One successful launch-gate unlock (correct PIN against an existing PIN). */
    fun onLaunchUnlock(state: State, now: Long, zone: TimeZone): State {
        val normalized = normalize(state, now, zone)
        return normalized.copy(lastUnlock = now)
    }
}
