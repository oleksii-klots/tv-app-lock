# Design: Clear the grace period when the TV sleeps or the screensaver starts

## Context

Grace lives in two places that must agree: `Prefs.unlockUntil()` (SharedPreferences, wall clock) and the
`unlockUntil` field of `LockPollService` (`app/src/main/java/com/alexk/tvlock/LockPollService.kt`).
`onUnlocked()` writes both; `tick()` re-reads the prefs copy only on the gate path
(`unlockUntil = Prefs(this).unlockUntil()` right before the `t in blocked` check). Any clearing that
writes prefs but leaves the field stale is invisible for the rest of the process lifetime.

## Decisions

**1. Where the idle signal comes from: a receiver registered by the running service, not the manifest.**
`ACTION_SCREEN_OFF` / `ACTION_SCREEN_ON` are never delivered to manifest-declared receivers, so they are
registered from `LockPollService.onCreate()` (the service is `START_STICKY` with a 5-minute
`AlarmManager` keep-alive) and unregistered in `onDestroy()`. `BootReceiver` stays untouched — it keeps
owning reboot semantics. `ACTION_DREAMING_STARTED` / `ACTION_DREAMING_STOPPED` ride in the same receiver.

**2. Timing: monotonic clock, one threshold, one clear per idle episode.**
`screenOffAt = SystemClock.elapsedRealtime()` on `ACTION_SCREEN_OFF`; elapsed time since then is compared
against `IDLE_CLEAR_MS = 60_000`. Elapsed time, not wall clock, because the box can suspend — a suspend
inside the off window must still count as idle. A boolean episode flag makes the clear fire exactly once
per episode, so a long night does not re-clear (and re-log) on every 120 ms tick.

**3. The threshold is evaluated in the poll loop, not only on `ACTION_SCREEN_ON`.**
`tick()` runs every 120 ms and evaluates the pending episode, so grace is cleared even when the screen-on
broadcast is missed or the service was suspended through the whole episode. `ACTION_SCREEN_ON` still
resolves the episode immediately on wake (final answer without waiting for the next tick) and resets the
bookkeeping when the off window was short.

**4. `screenOffAt` is persisted** (elapsed-realtime value in prefs, `0` = screen on) so a process restart
in the middle of an idle episode can still resolve it at `onCreate()` instead of losing the episode.

**5. Dream start clears immediately, with no debounce.** The dream only starts after the device's own idle
timeout (typically 5–15 min), which is far above the 60 s screen-off threshold; debouncing it would only
add a window in which the dream is on screen and grace is still open.

**6. Wake re-gate is presence-based, once.** After an idle clear the service sets a one-shot
`pendingIdleRecheck` flag. In `tick()`, if the screen is interactive, the flag is set, and the current top
package is blocked, the gate is raised without requiring a `foregroundChanged` event — across a sleep the
blocked app often resumes without emitting a new `MOVE_TO_FOREGROUND`, and waiting for one would make the
whole change invisible. The existing `now >= unlockUntil` guard stays in force, so an app opened inside a
still-valid grace is never gated by this path.

**7. Fail-safe direction: false negatives, not false positives.** A missed registration or a ROM that
never sends these broadcasts leaves today's behaviour in place (grace survives). Clearing grace is a
lock-tightening action, so it is taken only on a positive, measured idle signal — never as an error path.

## Alternatives considered

- *Manifest-declared receiver for screen on/off* — impossible, the platform only delivers these to
  dynamically registered receivers.
- *Polling `PowerManager.isInteractive()` in `tick()`* — works, but costs a binder call 8×/s and only
  samples state; it is kept as the secondary resolve-on-wake check, not as the primary detector.
- *A shorter or zero threshold* — rejected: HDMI-CEC input switches and brief blankings would end a
  legitimate evening unlock.
- *Clearing only the timed modes and keeping `-1`* — rejected by the maintainer: an unlock is for the
  current viewing session, in every mode.
- *Reusing the wrong-PIN throttle state* — rejected: idle clearing is about the grace window, and
  touching the attempt counter would silently reward or punish unrelated attempts.

## Risks

- A ROM that keeps the box fully awake while the screen is off and never sends screen-off broadcasts
  would see no clear; the file log makes that diagnosable (`idle:` lines).
- If the service is killed and only restarted by the 5-minute keep-alive, a short idle episode that began
  and ended inside that gap is resolved from the persisted `screenOffAt` at start, not live.
