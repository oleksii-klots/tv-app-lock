# Change: Wrong-PIN backoff on the PIN gate

## Why

A 4-digit PIN has 10,000 combinations, and today every PIN verification surface accepts unlimited wrong
attempts: `PinActivity.checkPin()` shows the wrong-PIN message and re-enables entry immediately
(`app/src/main/java/com/alexk/tvlock/PinActivity.kt`), and the settings-entry check in
`MainActivity.confirmPin()` (`verifyMode`) behaves the same way. A patient child can therefore brute-force
the PIN over a few evenings. The app positions itself as child resistance; unlimited retries are the main
remaining hole in that claim.

## What Changes

- The 5th consecutive wrong PIN verification starts a **30-second cooldown**. During the cooldown digit
  input is ignored and a visible countdown is shown — the refusal is never silent.
- The cooldown is fixed at 30 seconds with no escalation: from the 6th wrong attempt on, **every** further
  wrong attempt costs a new 30-second cooldown (the attempt counter does not reset when a cooldown
  expires). A full 10,000-combination brute force then costs ~830 hours of continuous guessing.
- The attempt counter and the cooldown deadline are **persisted** (same SharedPreferences as the PIN
  itself) so they survive the gate being dismissed and re-raised, screen changes, process restarts and
  device reboot. The counter resets **only** on a successful PIN verification — backing out of the gate
  never resets it.
- One shared counter covers **both** verification surfaces: the app-launch gate (`PinActivity`) and the
  settings-entry check (`MainActivity`, `verifyMode`).
- Wrong attempts, cooldown start and cooldown expiry are appended to the app's existing file log
  (`FileLogger`), which already records gate decisions.
- Version bump to versionName `1.29` / versionCode 30 (`app/build.gradle.kts` is the version authority).

## Impact

- `pin-gate` (new capability) — ADDED: throttling, cooldown visibility, persistence and reset semantics,
  shared counter across surfaces, logging of throttle events.
- Unchanged: the correct-PIN path (accepted whenever no cooldown is active), grace-period behaviour, the
  hidden-keypad gesture and its focus scope, the settings PIN gate itself, the empty default blocked list.
- No new permissions, no new screens, no new framework APIs (all APIs used exist since API 1; `minSdk 21`
  holds trivially). New strings go to the default locale only — translations stay maintainer-handled.
- The PIN *setup* flow (saving a new PIN) is not a verification and is not throttled.
