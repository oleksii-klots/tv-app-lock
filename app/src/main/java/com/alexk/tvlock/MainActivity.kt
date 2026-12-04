package com.alexk.tvlock

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import java.util.Date
import java.util.TimeZone

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var activityText: TextView
    private lateinit var graceBtn: Button
    private lateinit var keypad: KeypadHelper
    private lateinit var prefs: Prefs
    private var pinBuffer = ""
    private var pinMode = false
    private var verifyMode = false   // PIN gate over the settings screen
    private var unlocked = false
    private var expectSubScreen = false // round-trip to our own picker keeps the session

    /** Wrong-PIN cooldown countdown; the deadline itself lives in Prefs, never only here */
    private val cooldown = PinCooldownTicker()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)
        statusText = findViewById(R.id.status_text)
        activityText = findViewById(R.id.activity_text)
        graceBtn = findViewById(R.id.btn_grace)

        findViewById<Button>(R.id.btn_setup_pin).setOnClickListener { showPinEntry() }
        graceBtn.setOnClickListener { cycleGrace() }
        findViewById<Button>(R.id.btn_blocked).setOnClickListener {
            expectSubScreen = true
            startActivity(Intent(this, BlockedAppsActivity::class.java))
        }
        findViewById<Button>(R.id.btn_service).setOnClickListener {
            // request usage-stats access — the only permission the guardian needs
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                Toast.makeText(this, R.string.no_usage_settings, Toast.LENGTH_LONG).show()
            }
        }
        findViewById<TextView>(R.id.version_text).text =
            "TV App Lock  v " + (try {
                packageManager.getPackageInfo(packageName, 0).versionName
            } catch (_: Exception) { "?" })
        keypad = KeypadHelper(this, findViewById(R.id.main_root),
            onDigit = { kPinDigit(it) }, onBackspace = { kPinBack() }, onClear = { kPinClear() })
        // Settings are PIN-gated (the launcher icon stays visible on purpose): a child
        // who finds the app must not be able to change the PIN, blocked list or grace.
        // First run has no PIN yet — nothing to protect, setup must stay reachable.
        unlocked = Prefs(this).pin().isEmpty()
        setSettingsEnabled(unlocked)
        if (unlocked) updateStatus() else startVerify()
    }

    override fun onResume() {
        super.onResume()
        if (hasUsageAccess()) {
            startServiceIfAllowed()
            LockPollService.instance?.reloadPrefs()
        }
        // fail-closed: re-lock on every return to this activity, except the
        // round-trip to our own sub-screen (blocked-apps picker)
        if (expectSubScreen) {
            expectSubScreen = false
        } else if (Prefs(this).pin().isNotEmpty()) {
            unlocked = false
            setSettingsEnabled(false)
            startVerify()
        }
        if (unlocked) updateStatus()
    }

    private fun hasUsageAccess(): Boolean {
        return try {
            val appops = getSystemService(APP_OPS_SERVICE) as android.app.AppOpsManager
            // checkOpNoThrow is API 19+; unsafeCheckOpNoThrow is API 29+ and threw an
            // uncaught NoSuchMethodError on Android 9 (issue #1) — catch Throwable too,
            // an Error is not an Exception
            val mode = appops.checkOpNoThrow(
                android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), packageName)
            mode == android.app.AppOpsManager.MODE_ALLOWED
        } catch (_: Throwable) { false }
    }

    private fun startServiceIfAllowed() {
        try { startForegroundService(Intent(this, LockPollService::class.java)) }
        catch (_: Exception) {}
    }

    private fun cycleGrace() {
        val p = Prefs(this)
        val cur = p.graceMinutes()
        val idx = Prefs.GRACE_CYCLE.indexOf(cur).let { if (it < 0) 3 else it }
        val next = Prefs.GRACE_CYCLE[(idx + 1) % Prefs.GRACE_CYCLE.size]
        p.setGraceMinutes(next)
        LockPollService.instance?.reloadPrefs()
        Toast.makeText(this, getString(R.string.grace_set, graceLabel(next)), Toast.LENGTH_SHORT).show()
        updateStatus()
    }

    private fun graceLabel(v: Int): String = when {
        v < 0 -> getString(R.string.grace_reboot)
        v == 0 -> getString(R.string.grace_always)
        else -> "$v хв"
    }

    private fun updateStatus() {
        val p = Prefs(this)
        val running = LockPollService.instance != null
        val until = p.unlockUntil()
        val now = System.currentTimeMillis()
        val lockLine = when {
            until <= now -> getString(R.string.lock_armed)
            until == Long.MAX_VALUE -> getString(R.string.lock_open_now)
            else -> getString(R.string.lock_open_fmt,
                ((until - now + 59_999) / 60_000).toInt())
        }
        statusText.text = getString(
            R.string.status_fmt,
            if (p.pin().isEmpty()) "не встановлено ⚠️" else "встановлено ✅",
            p.blockedList().joinToString(", ").ifEmpty { "—" },
            graceLabel(p.graceMinutes()),
            if (!hasUsageAccess()) "немає дозволу на доступ ⚠️"
            else if (running) "активний ✅" else "зупинений ⚠️",
            lockLine)

        // Activity line: persisted counters, normalized on every render so a
        // midnight rollover self-corrects even while this screen stays open.
        val activity = LockActivityStats.normalize(
            p.lockActivityState(), now, TimeZone.getDefault())
        val lastUnlock = if (activity.lastUnlock == 0L)
            getString(R.string.activity_never)
        else
            android.text.format.DateFormat.getTimeFormat(this)
                .format(Date(activity.lastUnlock))
        activityText.text = getString(
            R.string.activity_fmt, lastUnlock, activity.failedToday)
    }

    private fun showPinEntry() {
        pinBuffer = ""
        pinMode = true
        currentFocus?.clearFocus() // button must not eat the OK key
        statusText.text = getString(R.string.enter_new_pin)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (pinMode) {
            val digit = keyToDigit(keyCode)
            if (digit != null) { kPinDigit(digit); return true }
            if (keyCode == KeyEvent.KEYCODE_DEL) { kPinBack(); return true }
            if (keyCode == KeyEvent.KEYCODE_BACK && keypad.onBackPressed()) return true
            if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                if (!keypad.visible) confirmPin()
                return true
            }
            keypad.onKeyDown(keyCode)
            return super.onKeyDown(keyCode, event)
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && keypad.onBackPressed()) return true
        keypad.onKeyDown(keyCode)
        return super.onKeyDown(keyCode, event)
    }

    private fun kPinDigit(d: String) {
        // only the settings-entry check is throttled; saving a new PIN never is
        if (verifyMode && coolingDown()) return
        if (pinBuffer.length < 4) {
            pinBuffer += d
            statusText.text = getString(R.string.pin_typing_fmt, "•".repeat(pinBuffer.length))
            if (pinBuffer.length == 4) confirmPin()
        }
    }

    private fun kPinBack() {
        if (verifyMode && coolingDown()) return
        if (pinBuffer.isNotEmpty()) {
            pinBuffer = pinBuffer.dropLast(1)
            statusText.text = getString(R.string.pin_typing_fmt, "•".repeat(pinBuffer.length))
        }
    }

    private fun kPinClear() {
        if (verifyMode && coolingDown()) return
        pinBuffer = ""
        statusText.text = getString(R.string.enter_new_pin)
    }

    private fun coolingDown(): Boolean =
        PinThrottle.isCoolingDown(prefs.pinThrottleState(), System.currentTimeMillis())

    /** Live countdown on the status line — the refusal is visible, never silent. */
    private fun startCooldown(deadline: Long) {
        pinBuffer = ""
        cooldown.start(
            until = deadline,
            render = { seconds -> statusText.text = getString(R.string.pin_cooldown_fmt, seconds) },
            onExpired = {
                onCooldownExpired()
                statusText.text = if (verifyMode) getString(R.string.enter_pin_unlock) else ""
            })
    }

    /**
     * Ends the cooldown while keeping the attempt counter: expiry never resets it,
     * only a successful verification does. Logged exactly once per cooldown.
     */
    private fun onCooldownExpired() {
        prefs.setPinCooldownUntil(0L)
        FileLogger.log("settings gate: cooldown expired")
    }

    /** A cooldown that is still running must come back with its remaining time. */
    private fun resumeCooldown() {
        val state = prefs.pinThrottleState()
        val now = System.currentTimeMillis()
        when {
            PinThrottle.isCoolingDown(state, now) -> startCooldown(state.cooldownUntil)
            // expired while we were away: record it once, keep the counter
            state.cooldownUntil != 0L -> onCooldownExpired()
        }
    }

    private fun registerWrongVerify() {
        val result = PinThrottle.onWrongAttempt(
            prefs.pinThrottleState(), System.currentTimeMillis())
        prefs.setPinThrottleState(result.state)
        // one daily tally shared with the launch gate (see LockActivityStats)
        prefs.setLockActivityState(LockActivityStats.onWrongAttempt(
            prefs.lockActivityState(), System.currentTimeMillis(), TimeZone.getDefault()))
        pinBuffer = ""
        FileLogger.log("settings gate: wrong attempt #${result.state.failedAttempts}")
        if (result.cooldownStarted) {
            FileLogger.log("settings gate: cooldown start " +
                "${PinThrottle.COOLDOWN_MS / 1000}s (attempt ${result.state.failedAttempts})")
            startCooldown(result.state.cooldownUntil)
        } else {
            statusText.text = getString(R.string.enter_pin_unlock)
            Toast.makeText(this, R.string.pin_wrong, Toast.LENGTH_LONG).show()
        }
    }

    private fun keyToDigit(k: Int): String? = when (k) {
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

    private fun confirmPin() {
        if (verifyMode && coolingDown()) return
        if (pinBuffer.length == 4) {
            if (verifyMode) {
                if (pinBuffer == prefs.pin()) {
                    // the only place the counter resets
                    prefs.setPinThrottleState(PinThrottle.onSuccess())
                    cooldown.stop()
                    verifyMode = false; pinMode = false; pinBuffer = ""
                    unlocked = true
                    setSettingsEnabled(true)
                    keypad.hide()
                    updateStatus()
                } else {
                    registerWrongVerify()
                }
            } else {
                Prefs(this).setPin(pinBuffer)
                Toast.makeText(this, R.string.pin_saved, Toast.LENGTH_LONG).show()
                pinBuffer = ""; pinMode = false
                keypad.hide() // auto-dismiss once the PIN is saved (issue #7)
                updateStatus()
            }
        } else {
            Toast.makeText(this, R.string.pin_need_4, Toast.LENGTH_LONG).show()
        }
    }

    /** PIN gate over the settings screen — reuses the same 4-digit entry machinery */
    private fun startVerify() {
        pinBuffer = ""
        verifyMode = true
        pinMode = true
        statusText.text = getString(R.string.enter_pin_unlock)
        // a cooldown persisted before this screen was re-entered resumes its countdown
        resumeCooldown()
    }

    override fun onPause() {
        super.onPause()
        cooldown.stop()
    }

    private fun setSettingsEnabled(enabled: Boolean) {
        for (id in listOf(R.id.btn_setup_pin, R.id.btn_grace, R.id.btn_blocked, R.id.btn_service)) {
            findViewById<Button>(id).isEnabled = enabled
        }
    }
}
