package com.alexk.tvlock

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.getSharedPreferences("tvlock", Context.MODE_PRIVATE)

    fun pin(): String = sp.getString("pin", "") ?: ""
    fun setPin(v: String) = sp.edit().putString("pin", v).apply()

    fun blockedList(): Set<String> =
        sp.getStringSet("blocked", emptySet()) ?: emptySet()

    fun setBlocked(pkgs: Set<String>) = sp.edit().putStringSet("blocked", pkgs).apply()

    /** -1 = до перезавантаження, 0 = завжди питати PIN */
    fun graceMinutes(): Int = sp.getInt("grace", 30)
    fun setGraceMinutes(v: Int) = sp.edit().putInt("grace", v).apply()

    /** persisted so a service restart cannot silently wipe an active grace window */
    fun unlockUntil(): Long = sp.getLong("unlock_until", 0L)
    fun setUnlockUntil(v: Long) = sp.edit().putLong("unlock_until", v).apply()
    fun closeGrace() = sp.edit().putLong("unlock_until", 0L).apply()

    /**
     * Screen-off episode bookkeeping for the idle relock rule
     * (`screen_off_at` is elapsed-realtime, 0 = no episode). Persisted so a
     * process restart in the middle of an idle episode can still resolve it.
     */
    fun idleState(): IdleRelock.State = IdleRelock.State(
        screenOffAt = sp.getLong("screen_off_at", IdleRelock.NO_EPISODE),
        cleared = sp.getBoolean("idle_cleared", false)
    )

    fun setIdleState(s: IdleRelock.State) = sp.edit()
        .putLong("screen_off_at", s.screenOffAt)
        .putBoolean("idle_cleared", s.cleared)
        .apply()

    /**
     * Consecutive wrong PIN verifications, shared by every verification surface
     * (app-launch gate and the settings-entry check). Persisted on purpose: it
     * must survive the gate being dismissed and re-raised, and a reboot. Reset
     * only after a successful verification.
     */
    fun pinFailedAttempts(): Int = sp.getInt("pin_failed_attempts", 0)
    fun setPinFailedAttempts(v: Int) = sp.edit().putInt("pin_failed_attempts", v).apply()

    /** Epoch millis when the wrong-PIN cooldown ends; 0 = no cooldown. */
    fun pinCooldownUntil(): Long = sp.getLong("pin_cooldown_until", 0L)
    fun setPinCooldownUntil(v: Long) = sp.edit().putLong("pin_cooldown_until", v).apply()

    fun pinThrottleState(): PinThrottle.State =
        PinThrottle.State(pinFailedAttempts(), pinCooldownUntil())

    fun setPinThrottleState(s: PinThrottle.State) {
        sp.edit()
            .putInt("pin_failed_attempts", s.failedAttempts)
            .putLong("pin_cooldown_until", s.cooldownUntil)
            .apply()
    }

    /**
     * Daily lock-activity tallies for the status screen. Separate from the
     * consecutive throttle counter above on purpose: the throttle resets on a
     * correct PIN, while the daily tally must survive success until midnight.
     */
    fun activityFailedDay(): String = sp.getString("activity_failed_day", "") ?: ""
    fun setActivityFailedDay(v: String) = sp.edit().putString("activity_failed_day", v).apply()

    fun activityFailedToday(): Int = sp.getInt("activity_failed_today", 0)
    fun setActivityFailedToday(v: Int) = sp.edit().putInt("activity_failed_today", v).apply()

    /** Epoch millis of the most recent launch-gate unlock; 0 = never. */
    fun activityLastUnlock(): Long = sp.getLong("activity_last_unlock", 0L)
    fun setActivityLastUnlock(v: Long) = sp.edit().putLong("activity_last_unlock", v).apply()

    fun lockActivityState(): LockActivityStats.State = LockActivityStats.State(
        failedDay = activityFailedDay(),
        failedToday = activityFailedToday(),
        lastUnlock = activityLastUnlock()
    )

    fun setLockActivityState(s: LockActivityStats.State) {
        sp.edit()
            .putString("activity_failed_day", s.failedDay)
            .putInt("activity_failed_today", s.failedToday)
            .putLong("activity_last_unlock", s.lastUnlock)
            .apply()
    }

    companion object {
        val GRACE_CYCLE = listOf(0, 5, 15, 30, 60, -1)
    }
}
