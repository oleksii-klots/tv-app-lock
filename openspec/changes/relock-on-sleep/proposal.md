# Change: Clear the grace period when the TV sleeps or the screensaver starts

## Why

`Prefs.unlockUntil()` (`app/src/main/java/com/alexk/tvlock/Prefs.kt`) is wall-clock state that nothing
reclaims while the TV is idle: an unlock granted in the evening is still open when the TV is switched on
the next morning, because the only thing that ends a grace window today is its own expiry or a reboot
(`BootReceiver` clears "until reboot" on `ACTION_BOOT_COMPLETED` only). Parents read an unlock as "for
this viewing session", so a grace period that survives sleep is a silent hole in the child-resistance
claim: the child turns the TV on in the morning and the blocked app opens with no PIN.

## What Changes

- **Screensaver (dream) start ends the grace period immediately.** `Intent.ACTION_DREAMING_STARTED` is
  only sent after the device's own idle timeout has elapsed (minutes), so it is already a "real" idle
  signal and needs no debounce.
- **A screen that stays off for 60 continuous seconds ends the grace period.** A momentary blanking —
  HDMI-CEC input switch, a flicker — is shorter and MUST NOT clear anything. The off duration is
  measured with `SystemClock.elapsedRealtime()` so time spent suspended counts.
- **Every grace mode is cleared, including `-1` (until reboot).** An unlock is for the current viewing
  session; only a real reboot keeps its existing `BootReceiver` semantics.
- **Clearing is persistent and immediate for the running service**: `Prefs.closeGrace()` plus the
  in-memory `unlockUntil` field in `LockPollService`, so no grace window survives inside a running
  process while prefs say it is gone.
- **On wake, a blocked app still in the foreground is re-gated** without waiting for a new
  `UsageStats` foreground-change event — the app may never emit one across a sleep, which would leave
  the cleared grace with no visible effect.
- Idle-clear decisions are appended to the existing `FileLogger` log, same as other gate decisions.
- Version bump to versionName `1.30` / versionCode 31 (`app/build.gradle.kts` is the version authority).

## Impact

- `grace-period` (new capability) — ADDED: dream/screen-off detection, the 60-second idle threshold,
  scope over all grace modes, persistence and in-memory reset, wake re-gating, logging.
- Unchanged: the PIN itself, the blocked list, the wrong-PIN counter and cooldown from `wrong-pin-backoff`
  (idle clearing MUST NOT touch throttle state), the grace cycle values `0/5/15/30/60/-1`, the settings
  PIN gate, the hidden keypad and its focus scope, the empty default blocked list, and reboot behaviour.
- No new permissions, no new screens, no new user-visible strings (the status line already renders grace
  from prefs). `ACTION_SCREEN_OFF` / `ACTION_SCREEN_ON` MUST be registered dynamically from
  `LockPollService` — manifest-declared receivers do not receive them. `ACTION_DREAMING_STARTED` /
  `ACTION_DREAMING_STOPPED` (API 17) and `SystemClock.elapsedRealtime()` (API 1) are below `minSdk 21`.
- Both idle paths are independent: if a device never sends dream broadcasts, screen-off detection still
  clears grace, and vice versa. A failure to register or receive MUST NOT crash the service.
