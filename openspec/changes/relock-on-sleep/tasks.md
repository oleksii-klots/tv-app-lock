# Tasks: Clear the grace period when the TV sleeps or the screensaver starts

Implementation happens on the feature branch `feat/relock-on-sleep` with one pull request that also carries
these OpenSpec files. Section 5 is release work and belongs to a separate card.

Build environment (the Hermes host has no Java/Android SDK): run every Gradle command through the build
container —

    docker run --rm -v /root/tvlock:/project -v tvlock-gradle-cache:/root/.gradle -w /project \
        tvlock-build:latest gradle --no-daemon lint test

## 1. Idle detection plumbing

- [x] 1.1 Add a small pure-Kotlin decision helper (e.g. `IdleRelock.kt`) holding the whole rule: dream
      start ⇒ clear; screen-off duration ≥ `IDLE_CLEAR_MS` (60 s, elapsed-realtime based) ⇒ clear; below
      the threshold ⇒ keep; one clear per episode. No Android imports, so it is unit-testable.
      → `app/src/main/java/com/alexk/tvlock/IdleRelock.kt` (`State`, `Verdict`, `onScreenOff`,
      `onDreamStart`, `onTickOff`, `resolveOnWake`, `endsGrace`; stdlib only).
- [x] 1.2 `Prefs.kt`: persist the screen-off episode start (`elapsedRealtime`, `0` = screen on) next to the
      existing grace keys, and reuse `closeGrace()` for clearing. Do not touch the wrong-PIN throttle keys.
      → `idleState()` / `setIdleState()` on `screen_off_at` + `idle_cleared`; throttle keys untouched.
- [x] 1.3 `LockPollService.onCreate()`: register a dynamic receiver for `ACTION_SCREEN_OFF`,
      `ACTION_SCREEN_ON`, `ACTION_DREAMING_STARTED`, `ACTION_DREAMING_STOPPED`; unregister in
      `onDestroy()`. Wrap registration in `try/catch (Throwable)` — an `Error` is not an `Exception`, and
      `minSdk 21` means every framework call must be audited against API 21, not against the API-34 test
      device.
      → `registerIdleReceiver()` in `onCreate`, `unregisterReceiver` in `onDestroy`, whole block in
      `catch (Throwable)`; API 33+ branch passes `RECEIVER_NOT_EXPORTED`.
- [x] 1.4 Receiver handling: `SCREEN_OFF` records the episode start (persisted); `SCREEN_ON` resolves the
      episode (clear at ≥ 60 s, otherwise reset the bookkeeping); `DREAMING_STARTED` clears immediately.
      Every clear writes prefs **and** resets the service's in-memory `unlockUntil` field — otherwise the
      clear is invisible until the next process restart.
      → single clear path `clearGraceForIdle()`: `closeGrace()` + `unlockUntil = 0L` + re-gate flag + log.
- [x] 1.5 `tick()`: evaluate a pending off episode against the threshold so the clear also happens when
      `SCREEN_ON` is never delivered; keep it to one clear per episode.
      → `evaluateIdle()` at the top of `tick()`; the persisted `idle_cleared` flag keeps it to one clear.
- [x] 1.6 `onCreate()`: resolve an episode that is still persisted from before a process restart (screen
      interactive + off duration ≥ threshold ⇒ clear).
      → `resolvePersistedIdle()`; a still-off episode is left to `evaluateIdle()`.
- [x] 1.7 Wake re-gate: after an idle clear set a one-shot re-check flag; in `tick()`, when the screen is
      interactive and the current top package is blocked, `raiseGate()` without requiring a
      `foregroundChanged` event. Keep the existing `now >= unlockUntil` guard so a valid grace is never
      broken by this path.
      → `pendingIdleRecheck`, cleared on re-gate / fresh unlock / `reloadPrefs()`.
- [x] 1.8 FileLogger entries for dream-start clear, screen-off clear (with measured seconds) and
      below-threshold episodes that were kept.
      → `idle: …` lines: `dream start — grace CLEARED`, `screen off 63s — grace CLEARED`,
      `screen on after 20s — grace kept (<60s)`.

## 2. Tests

- [x] 2.1 Unit-test the decision helper in `app/src/test/java/com/alexk/tvlock/` (JUnit 4, same style as
      `PinThrottleTest.kt`): 59 s keeps / 60 s clears, dream start clears, one clear per episode,
      until-reboot grace is cleared, no clear without a positive idle signal, no clear on a resolve error.
      → `IdleRelockTest.kt`, 8 tests covering all six clauses plus episode restart.
- [x] 2.2 `gradle --no-daemon test` passes; report the exact counts.
      → GREEN: 16 tests, 0 failures, 0 errors (IdleRelockTest 8 + PinThrottleTest 8), debug and release.
- [x] 2.3 `gradle --no-daemon lint` — the pre-existing baseline on `main` is **11 errors / 30 warnings**
      (verified on a pristine checkout). Report the numbers; new findings on touched lines are not
      acceptable, pre-existing ones stay out of scope.
      → 11 errors / 30 warnings, identical to the baseline; the only `LockPollService` finding is the
      pre-existing `USAGE_STATS_SERVICE` `InlinedApi` warning. No findings on the new code.
- [x] 2.4 `gradle --no-daemon assembleDebug` builds clean.
      → BUILD SUCCESSFUL, `app-debug.apk` produced (versionCode 31 / 1.30).

## 3. Version and docs (same pull request)

- [x] 3.1 Bump `app/build.gradle.kts` (the version authority): `versionCode = 31`,
      `versionName = "1.30"`.
- [x] 3.2 Add the behaviour to `README.md` and mirror the same line in `README.ua.md` (both files stay
      in sync).
      → "Relock on sleep" row in the feature table of both files.

## 4. Pull request

- [x] 4.1 Commit code + these OpenSpec files on `feat/relock-on-sleep`, push the branch, open a PR against
      `main` (fixes #11). Do not merge — merging happens after the pre-merge device test and the
      maintainer's review.

## 5. Release (separate card — NOT in this pull request)

- [ ] 5.1 After the PR is merged: tag `v1.30` on `main`, push the tag, confirm the GitHub Actions release
      published `tvapplock-release.apk` + `SHA256SUMS`.
- [ ] 5.2 On the verification device: behaviour matrix — dream start clears grace; screen off ≥ 60 s
      clears; 20 s blanking keeps; until-reboot grace is cleared by sleep; wake into a blocked app raises
      the gate; log lines present in `tvlock.log`.
