package com.alexk.tvlock

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.TimeZone

class PinActivity : Activity() {

    private lateinit var display: TextView
    private lateinit var keypad: KeypadHelper
    private lateinit var prefs: Prefs
    private var entered = ""

    /** Wrong-PIN cooldown countdown; the deadline itself lives in Prefs, never only here */
    private val cooldown = PinCooldownTicker()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pin)
        display = findViewById(R.id.pin_display)
        prefs = Prefs(this)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        keypad = KeypadHelper(this, findViewById(R.id.pin_root),
            onDigit = { feed(it) }, onBackspace = { back() }, onClear = { clear() })
    }

    override fun onResume() {
        super.onResume()
        // a cooldown started before this screen was dismissed/re-raised, or before a
        // process restart, resumes with its remaining time — the gate is never silent
        val state = prefs.pinThrottleState()
        val now = System.currentTimeMillis()
        when {
            PinThrottle.isCoolingDown(state, now) -> startCooldown(state.cooldownUntil)
            // expired while we were away: record it once, keep the counter
            state.cooldownUntil != 0L -> onCooldownExpired()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Launch-shortcut hardware keys must be consumed while the gate is up,
        // otherwise the system relaunches the blocked app over the PIN screen
        // and sustains the swap storm that deadlocks change-only gating.
        if (isShortcutLaunchKey(keyCode)) return true
        val digit = when (keyCode) {
            KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> "0"
            KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> "1"
            KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> "2"
            KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> "3"
            KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> "4"
            KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> "5"
            KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> "6"
            KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> "7"
            KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> "8"
            KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> "9"
            else -> null
        }
        if (digit != null) { feed(digit); return true }
        if (keyCode == KeyEvent.KEYCODE_BACK && keypad.onBackPressed()) return true
        if (keyCode == KeyEvent.KEYCODE_DEL && entered.isNotEmpty()) { back(); return true }
        keypad.onKeyDown(keyCode)
        return super.onKeyDown(keyCode, event)
    }

    private fun coolingDown(): Boolean =
        PinThrottle.isCoolingDown(prefs.pinThrottleState(), System.currentTimeMillis())

    private fun feed(d: String) {
        // during a cooldown every digit is ignored: evaluating entries would keep the
        // guess rate unbounded and the throttle would protect nothing
        if (coolingDown()) return
        if (entered.length < 4) {
            entered += d
            display.text = "•".repeat(entered.length)
            if (entered.length == 4) checkPin()
        }
    }

    private fun back() {
        if (coolingDown()) return
        if (entered.isNotEmpty()) {
            entered = entered.dropLast(1)
            display.text = "•".repeat(entered.length)
        }
    }

    private fun clear() {
        if (coolingDown()) return
        entered = ""
        display.text = ""
    }

    private fun checkPin() {
        val expected = prefs.pin()
        if (expected.isEmpty() || entered == expected) {
            // the only place the counter resets
            prefs.setPinThrottleState(PinThrottle.onSuccess())
            if (expected.isNotEmpty()) {
                // launch-gate unlock only — settings success and the no-PIN
                // auto-accept path must not move the last-unlock time
                prefs.setLockActivityState(LockActivityStats.onLaunchUnlock(
                    prefs.lockActivityState(), System.currentTimeMillis(), TimeZone.getDefault()))
            }
            accepted = true
            LockPollService.instance?.onUnlocked()
            Toast.makeText(this, R.string.unlocked, Toast.LENGTH_SHORT).show()
            finish()
        } else {
            registerWrongAttempt()
        }
    }

    private fun registerWrongAttempt() {
        val result = PinThrottle.onWrongAttempt(
            prefs.pinThrottleState(), System.currentTimeMillis())
        prefs.setPinThrottleState(result.state)
        // one daily tally shared with the settings gate (see LockActivityStats)
        prefs.setLockActivityState(LockActivityStats.onWrongAttempt(
            prefs.lockActivityState(), System.currentTimeMillis(), TimeZone.getDefault()))
        entered = ""
        FileLogger.log("pin gate: wrong attempt #${result.state.failedAttempts}")
        if (result.cooldownStarted) {
            FileLogger.log("pin gate: cooldown start " +
                "${PinThrottle.COOLDOWN_MS / 1000}s (attempt ${result.state.failedAttempts})")
            startCooldown(result.state.cooldownUntil)
        } else {
            display.text = getString(R.string.wrong_pin)
            display.postDelayed({
                if (!coolingDown()) display.text = ""
            }, 1500)
        }
    }

    /** Live countdown on the existing entry line — the refusal is visible, never silent. */
    private fun startCooldown(deadline: Long) {
        entered = ""
        cooldown.start(
            until = deadline,
            render = { seconds -> display.text = getString(R.string.pin_cooldown_fmt, seconds) },
            onExpired = {
                onCooldownExpired()
                display.text = ""
            })
    }

    /**
     * Ends the cooldown while keeping the attempt counter: expiry never resets it,
     * only a successful verification does. Logged exactly once per cooldown.
     */
    private fun onCooldownExpired() {
        prefs.setPinCooldownUntil(0L)
        FileLogger.log("pin gate: cooldown expired")
    }

    private var accepted = false

    override fun onPause() {
        super.onPause()
        cooldown.stop()
        if (!accepted) LockPollService.instance?.onGateDismissed()
    }

    // Launch-shortcut class of the RT-G2 remote.
    //   268  = the dedicated YouTube button. There is NO public named constant for
    //          it in android.view.KeyEvent (KEYCODE_YOUTUBE is not a real SDK symbol;
    //          it is the raw int the button emits).
    //   177  = the dedicated Netflix/SmartTube button = KeyEvent.KEYCODE_MENU
    //          (stock AOSP names 177 MENU; forensics 20.09: it relaunches the
    //          blocked app over the gate).
    // DPAD / navigation-DPAD keys are deliberately NOT consumed — the PIN UI still
    // runs on the D-pad, 3×DPAD_UP within 2 s summons the hidden keypad, and BACK
    // hides it without leaving the screen.
    private val LAUNCH_SHORTCUTS: Set<Int> = setOf(
        268,                       // RT-G2 YouTube button (raw keycode)
        KeyEvent.KEYCODE_MENU,     // 177 — RT-G2 Netflix/SmartTube button
    )

    private fun isShortcutLaunchKey(keyCode: Int): Boolean = LAUNCH_SHORTCUTS.contains(keyCode)
}
