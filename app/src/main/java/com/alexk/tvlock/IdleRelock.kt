package com.alexk.tvlock

/**
 * Idle rule: the grace period ends when the TV idles.
 *
 * Why: an unlock is for the current viewing session. If the box goes to sleep or
 * the screensaver (dream) starts, the next person at the remote must type the PIN
 * again — in every grace mode, including the `-1` ("until reboot") one.
 *
 * The whole rule lives here, with no Android imports, so it can be unit-tested on
 * the JVM (see [IdleRelockTest]). The service owns broadcasts, prefs and logging.
 *
 * Semantics (pinned by the `relock-on-sleep` spec):
 *  - dream start ⇒ clear, immediately, no debounce;
 *  - screen off for >= [IDLE_CLEAR_MS] ⇒ clear;
 *  - screen off for less ⇒ keep (momentary blanking must not end an evening unlock);
 *  - exactly one clear per off episode;
 *  - no positive, measured idle signal ⇒ no clear (false negatives, never false
 *    positives: clearing grace is a lock-tightening action).
 *
 * All times are [android.os.SystemClock.elapsedRealtime] milliseconds, not wall
 * clock: the box can suspend, and a suspend inside the off window still counts.
 */
object IdleRelock {

    /** Screen-off time that counts as idle. Momentary blanking stays below it. */
    const val IDLE_CLEAR_MS = 60_000L

    /** [State.screenOffAt] sentinel: no off episode in progress (screen on / unknown). */
    const val NO_EPISODE = 0L

    /**
     * Persisted idle bookkeeping.
     *
     * @param screenOffAt elapsed-realtime of ACTION_SCREEN_OFF, or [NO_EPISODE]
     * @param cleared whether this episode already ended the grace (one clear per episode)
     */
    data class State(val screenOffAt: Long = NO_EPISODE, val cleared: Boolean = false)

    /** What the caller must do now. [KEEP] is reported only when an episode resolves short. */
    enum class Verdict { NONE, KEEP, CLEAR }

    /** @param idleMs measured idle length; 0 when there was nothing to measure. */
    data class Decision(val state: State, val verdict: Verdict, val idleMs: Long = 0L)

    /** The screen just went off: open an episode. */
    fun onScreenOff(now: Long): State = State(now, cleared = false)

    /** The dream (screensaver) started: grace ends now and any off episode is cancelled. */
    fun onDreamStart(): Decision = Decision(State(), Verdict.CLEAR)

    /**
     * Evaluates a pending episode while the screen is off. Called from the poll
     * loop so the clear also happens when ACTION_SCREEN_ON is never delivered.
     */
    fun onTickOff(state: State, now: Long): Decision {
        if (state.screenOffAt == NO_EPISODE) return Decision(state, Verdict.NONE)
        val idle = now - state.screenOffAt
        // Clock going backwards (or a value from before a reboot): no positive
        // signal → no clear, and drop the unusable bookkeeping.
        if (idle < 0L) return Decision(State(), Verdict.NONE)
        if (state.cleared) return Decision(state, Verdict.NONE, idle)
        return if (idle >= IDLE_CLEAR_MS) {
            Decision(State(state.screenOffAt, cleared = true), Verdict.CLEAR, idle)
        } else {
            Decision(state, Verdict.NONE, idle)
        }
    }

    /**
     * Resolves a pending episode at wake time (ACTION_SCREEN_ON, a poll-loop
     * resolve when the screen is interactive again, or a restart resolve). The
     * episode is over either way, so the returned state is always empty.
     */
    fun resolveOnWake(state: State, now: Long): Decision {
        if (state.screenOffAt == NO_EPISODE) return Decision(State(), Verdict.NONE)
        val idle = now - state.screenOffAt
        if (idle < 0L) return Decision(State(), Verdict.NONE)
        if (state.cleared) return Decision(State(), Verdict.NONE, idle)
        return if (idle >= IDLE_CLEAR_MS) {
            Decision(State(), Verdict.CLEAR, idle)
        } else {
            Decision(State(), Verdict.KEEP, idle)
        }
    }

    /**
     * Whether an idle clear must be written. Idle clearing applies to every grace
     * mode — including `-1` "until reboot", whose deadline is [Long.MAX_VALUE] —
     * so any non-zero deadline is ended by idling.
     */
    fun endsGrace(unlockUntil: Long): Boolean = unlockUntil != 0L
}
