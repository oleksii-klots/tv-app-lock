# Design: Failed-attempt visibility on the status line

## Decisions

1. **State lives in the existing SharedPreferences** (`Prefs.kt`), never in memory: `activity_failed_day`
   (String, local `yyyyMMdd`), `activity_failed_today` (Int) and `activity_last_unlock` (Long, epoch
   millis, 0 = none). Prefs are the only state that survives a process restart and reboot.
2. **Pure, testable rule object** (`LockActivityStats`, JVM unit-testable, like `PinThrottle`): holds a
   `State(failedDay, failedToday, lastUnlock)` and exposes `normalize(state, now, zone)` (zero the count
   and restamp the day when the local day changed), `onWrongAttempt(state, now, zone)` (normalize then
   increment) and `onLaunchUnlock(state, now, zone)` (normalize then set `lastUnlock = now`). `now` and the
   timezone are injected so the day boundary is testable on the JVM; `Calendar` / `SimpleDateFormat` are
   `java.*`, available on the JVM. Activities own persistence and rendering.
3. **Day key is the local `yyyyMMdd` string**, computed from `now` with the default timezone. Comparing
   the stored key to today's key on every read and every increment gives the rollover for free — no alarm,
   no midnight broadcast, no background work. `updateStatus()` calls `normalize` so a day change while
   the screen is open self-corrects on the next render.
4. **Two event hooks, no new logging.** Increment the daily count at the two existing wrong-PIN sites —
   `PinActivity.registerWrongAttempt()` and `MainActivity.registerWrongVerify()` — the same places that
   already call `FileLogger.log(...)`. Record `lastUnlock` in the success branch of
   `PinActivity.checkPin()` (a correct PIN against an existing PIN, i.e. the launch-gate unlock). The
   settings-gate success branch and the empty-PIN auto-accept branch are left untouched. No parsing of
   `tvlock.log` and no new `FileLogger` lines: the counters are fed at the source events.
5. **"Last unlock" is launch-gate-only** (issue #12 decision): settings-screen success does not move it,
   so the line answers "when was a blocked app last opened with the correct PIN", not "when were settings
   opened".
6. **Rendering: one dedicated `TextView`** (`@+id/activity_text`) added below `status_text` in
   `activity_main.xml`, populated in `MainActivity.updateStatus()` alongside the status block. A separate
   view keeps the five-line `status_fmt` untouched and lets the line be styled legibly (same order of size
   as the existing status text) — consistent with the "readable from across the room" rule. The line is
   formatted from one default-locale format string; `lastUnlock == 0` renders a neutral "never"
   placeholder, and `failedToday` renders as an integer (0 when none).
7. **Time formatting** uses the platform locale-aware time formatter
   (`android.text.format.DateFormat.getTimeFormat`), so it shows 18:42 in 24-hour locales and a 12-hour
   equivalent elsewhere; this is a thin, Android-dependent render step, while the arithmetic stays in the
   pure helper and is unit-tested.
8. **Strings ship in both app locales.** Reference wording lives in `res/values/strings.xml` (default,
   English) with `tools:ignore` for the `%d` phrase; Ukrainian wording lives in `res/values-uk/strings.xml`,
   supplied by the maintainer (AGENTS.md: translations are maintainer-handled, never machine-invented).
   `activity_fmt`, `activity_never` and `pin_cooldown_fmt` MUST exist in both locales so the status screen
   never mixes English into an otherwise Ukrainian UI — added after the v1.31 device test exposed the
   English fallback. README rows are mirrored (EN + UA) as docs, which is a separate convention.
9. **minSdk 21 audit**: SharedPreferences, `java.util.Calendar` / `SimpleDateFormat`,
   `System.currentTimeMillis()` and `android.text.format.DateFormat` are all API 1. No new framework APIs
   → the API-28 `NoSuchMethodError` class of bug cannot apply.
10. **Version**: bump `versionCode` 31→32 and `versionName` "1.30"→"1.31" in `app/build.gradle.kts`.

## Non-goals

- Any change to locking, grace, PIN, backoff/cooldown or overlay behaviour — this is purely additive.
- Deriving the numbers by parsing `tvlock.log` (rejected: trimmed at 256 KB, unstructured, main-thread
  I/O, not durable across reboots) or reusing the v1.29 consecutive throttle counter (rejected: it resets
  on success).
- Attempt history, per-app counts, weekly/monthly totals, or a separate activity screen.
- Updating "Last unlock" from the settings gate or the no-PIN auto-accept path.
