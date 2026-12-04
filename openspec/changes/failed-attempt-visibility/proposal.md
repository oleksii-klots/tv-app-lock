# Change: Failed-attempt visibility on the status line

## Why

The app already records lock activity — every wrong PIN attempt and every successful launch unlock is an
event in its file log (`FileLogger`) — but none of it is visible to a parent without pulling the log over
adb. A parent cannot tell at a glance whether someone tried the PIN while they were away. GitHub issue #12
asks to surface that activity on the main screen's status line, turning existing events into parent-facing
awareness and deterrence. It pairs with the wrong-PIN backoff shipped in v1.29, and is the smallest of the
three brainstormed improvements: one counter plus one label line. The app's standing rule is that lock
state must be readable from across the room; this extends that readability to recent activity.

## What Changes

- A new **activity line** is shown below the existing lock-state line on the main status screen, for
  example `Last unlock: 18:42 · 2 failed tries today`. It reports the time of the most recent successful
  launch unlock and the number of failed PIN tries so far today.
- Failed tries are counted for **both** verification surfaces: the app-launch gate (`PinActivity`) and the
  settings-entry check (`MainActivity`, `verifyMode`). Every wrong PIN against an existing PIN increments
  one daily total.
- The count is scoped to the **local calendar day**: it resets to zero when the local day rolls over,
  including while the screen is already open. "Today" is device-local time.
- "Last unlock" records the wall-clock time of the most recent **successful PIN on the app-launch gate**
  (opening a blocked app). A correct PIN on the settings screen does NOT update it, and the no-PIN-set
  auto-accept path does NOT count as an unlock.
- The daily count, its day stamp, and the last-unlock timestamp are **persisted** in the existing
  SharedPreferences (`Prefs.kt`), so they survive process restart and reboot. They are written at the
  same events the app already logs; **the feature does not parse the file log at render time** and does
  **not** reuse the v1.29 consecutive-throttle counter (that counter resets on success and is not a
  daily tally). No new log lines are required.
- Version bump to versionName `1.31` / versionCode 32 (`app/build.gradle.kts` is the version authority).
- README.md / README.ua.md features tables gain one mirrored row (v1.31+).

## Impact

- `lock-activity` (new capability) — ADDED: the activity line, the daily failed-try counter, the
  last-unlock timestamp, their persistence, day-rollover semantics and the empty state.
- Unchanged: the five existing `status_fmt` lines and the lock-state line, locking rules, grace-period
  behaviour, the wrong-PIN backoff/cooldown and its counter, PIN setup, the hidden keypad gesture and its
  focus scope, the file log. Recording activity MUST NOT alter any of these — it is purely additive.
- No new permissions, no new screens, no new framework APIs (SharedPreferences, `java.util` time APIs and
  the platform locale time formatter are all available since API 1; `minSdk 21` holds). New in-app strings
  ship in both the default (English) and Ukrainian locales, the Ukrainian supplied by the maintainer
  (AGENTS.md).
