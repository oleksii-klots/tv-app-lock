package com.alexk.tvlock

import android.os.Handler
import android.os.Looper

/**
 * Wrong-PIN backoff rules and the countdown renderer they drive.
 *
 * Why: a 4-digit PIN has 10,000 combinations, and before this class both
 * verification surfaces accepted unlimited retries. The rule is deliberately
 * tiny and pure so it can be unit-tested on the JVM: persistence and UI live in
 * the activities, the arithmetic lives here.
 *
 * Semantics (pinned by the `wrong-pin-backoff` spec):
 *  - attempts 1..4: no cooldown;
 *  - the 5th consecutive wrong attempt starts a fixed 30 s cooldown;
 *  - every further wrong attempt starts a fresh 30 s cooldown;
 *  - the counter does NOT reset when a cooldown expires — only on success.
 */
object PinThrottle {

    /** Wrong verifications that fit before the first cooldown. */
    const val MAX_WRONG_ATTEMPTS = 5

    /** Fixed cooldown; deliberately no escalation ladder. */
    const val COOLDOWN_MS = 30_000L

    /** Persisted throttle state: running wrong count + epoch-millis cooldown deadline. */
    data class State(val failedAttempts: Int = 0, val cooldownUntil: Long = 0L)

    data class WrongResult(val state: State, val cooldownStarted: Boolean)

    /**
     * Applies one wrong verification. [now] is passed in so the rule stays
     * clock-agnostic and testable.
     */
    fun onWrongAttempt(state: State, now: Long): WrongResult {
        val attempts = state.failedAttempts + 1
        val startsCooldown = attempts >= MAX_WRONG_ATTEMPTS
        val until = if (startsCooldown) now + COOLDOWN_MS else state.cooldownUntil
        return WrongResult(State(attempts, until), startsCooldown)
    }

    /** A correct verification is the only thing that clears the counter. */
    fun onSuccess(): State = State()

    fun isCoolingDown(state: State, now: Long): Boolean = state.cooldownUntil > now

    fun remainingMs(state: State, now: Long): Long =
        (state.cooldownUntil - now).coerceAtLeast(0L)

    /** Remaining seconds, rounded up so an active cooldown never displays 0. */
    fun remainingSeconds(state: State, now: Long): Int =
        ((remainingMs(state, now) + 999L) / 1000L).toInt()
}

/**
 * Renders a live countdown until [PinThrottle.State.cooldownUntil] and reports
 * the expiry exactly once. Uses [Handler] (API 1) — nothing newer than minSdk 21.
 */
class PinCooldownTicker(
    private val handler: Handler = Handler(Looper.getMainLooper())
) {
    private var deadline = 0L
    private var render: ((Int) -> Unit)? = null
    private var expiring: (() -> Unit)? = null

    private val tick = object : Runnable {
        override fun run() {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0L) {
                handler.removeCallbacks(this)
                deadline = 0L
                val done = expiring
                expiring = null
                render = null
                done?.invoke()
                return
            }
            render?.invoke(((left + 999L) / 1000L).toInt())
            handler.postDelayed(this, TICK_MS)
        }
    }

    /** Starts (or restarts) the countdown; [onExpired] fires once when it reaches zero. */
    fun start(until: Long, render: (Int) -> Unit, onExpired: () -> Unit) {
        stop()
        deadline = until
        this.render = render
        this.expiring = onExpired
        handler.post(tick)
    }

    fun stop() {
        handler.removeCallbacks(tick)
        deadline = 0L
        render = null
        expiring = null
    }

    private companion object {
        const val TICK_MS = 250L
    }
}
