# Design: Wrong-PIN backoff on the PIN gate

## Decisions

1. **State lives in the existing SharedPreferences** (`Prefs.kt`): `pin_failed_attempts` (Int) and
   `pin_cooldown_until` (Long, epoch millis). In-memory state would reset whenever the gate activity is
   destroyed and re-raised (the fail-closed re-lock path does exactly that), which would let a child clear
   the counter by backing out of the gate. Prefs are the only state that survives that, and a reboot.
2. **Counter semantics: consecutive wrong VERIFICATION attempts.** The counter increments on every wrong
   comparison against an existing PIN and resets to 0 **only** after a successful verification. It does NOT
   reset on cooldown expiry, gate dismiss, activity re-raise, process restart or reboot. Saving a new PIN
   is only reachable after a successful verification, so no separate reset hook is needed there.
3. **Cooldown model: fixed 30 seconds, no escalation.** An escalating ladder (30 s → 2 min → 5 min) was
   considered and rejected: more UI states and more tests for little gain. Fixed 30 s already makes a full
   10,000-combination brute force cost ~830 hours of continuous guessing (5 free attempts, then one guess
   per 30 s).
4. **During a cooldown all digit input is ignored** and the existing message line shows a live countdown in
   seconds. REJECTED: evaluating entries during the cooldown but throttling the feedback — if entries are
   still evaluated, the guess rate stays unbounded and the throttle protects nothing. The throttle must
   bound the guess *rate*, not the feedback rate. A correct PIN is therefore never blocked, only delayed by
   at most the remaining countdown. BACK keeps its current behaviour on every screen and never resets the
   counter.
5. **One shared counter for every verification surface**: `PinActivity.checkPin()` (app-launch gate) and
   `MainActivity.confirmPin()` in `verifyMode` (settings-entry gate) read and update the same Prefs values.
   Per-surface counters were rejected: 3 wrong at the gate plus 2 at settings would otherwise be free. The
   PIN setup branch (`verifyMode = false`, saving a new PIN) is not a verification and is not throttled.
6. **Strings: default locale only** (`res/values/strings.xml`), per the repository convention that
   translations are maintainer-handled. The countdown uses a `%d`-formatted string.
7. **Logging**: three events are appended to the existing `FileLogger` flight recorder — wrong attempt
   (with the running count), cooldown start, cooldown expiry. No new storage, no new permissions.
8. **minSdk 21 audit**: the change uses `SharedPreferences`, `System.currentTimeMillis()` and a
   `CountDownTimer`/`Handler` countdown — all API 1. No new framework APIs are introduced, so the
   API-28 `NoSuchMethodError` class of bug cannot apply here.

## Non-goals

- Escalating or per-app lockouts; a global (device-wide) counter is deliberate.
- Any change to grace semantics, the hidden keypad gesture or its focus scope.
- Blocking BACK or hiding lock state — the cooldown is always visible, in line with the app's rule that
  the parent must be able to read the lock's state from across the room.
- Parent-facing attempt history — tracked as idea 3 in the future-work issue.
