# Tasks: Wrong-PIN backoff on the PIN gate

Implementation happens on a feature branch with a pull request. Section 6 is release work and belongs to a
separate card — it is listed here only to name the version authority and the on-device matrix.

## 1. Persist the attempt state

- [x] 1.1 Add `pinFailedAttempts()` / `setPinFailedAttempts(Int)` and `pinCooldownUntil()` /
      `setPinCooldownUntil(Long)` to `Prefs.kt` (existing SharedPreferences).
      _Evidence: keys `pin_failed_attempts` / `pin_cooldown_until` in `Prefs.kt`._
- [x] 1.2 Extract the throttle rule into a small testable helper (wrong count → cooldown decision, reset
      only on success) and unit-test it: attempts 1–4 no cooldown, 5th wrong starts 30 s, expiry does not
      reset the counter, each further wrong starts a fresh 30 s, success resets to 0.
      _Evidence: `PinThrottle.kt` + `app/src/test/java/com/alexk/tvlock/PinThrottleTest.kt`;
      `./gradlew test` → 8 tests, 0 failures (see 4.1)._

## 2. Throttle both verification surfaces

- [x] 2.1 `PinActivity.checkPin()`: on wrong verification increment the counter and log the attempt; on
      the 5th consecutive wrong set the cooldown deadline (+30 s); on every further wrong set a fresh
      deadline (+30 s).
      _Evidence: `registerWrongAttempt()` calls `PinThrottle.onWrongAttempt` and persists the state._
- [x] 2.2 While a cooldown is active, ignore digit input in `feed()` and show a live countdown (seconds)
      on the existing display line; on expiry restore normal entry and log the expiry.
      _Evidence: `feed()` / `back()` / `clear()` return early while cooling down; `PinCooldownTicker`
      renders `pin_cooldown_fmt` every 250 ms and calls `onCooldownExpired()` once._
- [x] 2.3 On correct verification reset the counter to 0 and keep today's accept path unchanged
      (`onUnlocked()`, toast, `finish()`).
      _Evidence: `checkPin()` success branch adds `setPinThrottleState(PinThrottle.onSuccess())` only;
      `onUnlocked()` / toast / `finish()` untouched._
- [x] 2.4 `MainActivity.confirmPin()` in `verifyMode`: apply the same shared counter, cooldown freeze and
      countdown on the status line; the PIN-setup branch (`verifyMode = false`) stays unthrottled.
      _Evidence: `kPinDigit` / `kPinBack` / `kPinClear` / `confirmPin` guard on `verifyMode && coolingDown()`;
      `registerWrongVerify()` persists the shared state; the setup branch (`setPin`) is unchanged._
- [x] 2.5 On activity (re)create, read the persisted deadline and resume the countdown if a cooldown is
      still active — no state may live only in memory.
      _Evidence: `PinActivity.onResume()` and `MainActivity.resumeCooldown()` (from `startVerify()`)
      re-read `pinCooldownUntil`; an already-expired deadline is logged once and cleared._

## 3. Strings and logging

- [x] 3.1 Add the cooldown/countdown strings (with `%d` seconds) to `res/values/strings.xml` only —
      default locale, no invented translations (repo policy).
      _Evidence: `pin_cooldown_fmt` in the default locale only, with `tools:ignore="MissingTranslation"`
      and a comment pointing at AGENTS.md._
- [x] 3.2 Append wrong-attempt (with count), cooldown-start and cooldown-expiry events to the existing
      `FileLogger` log.
      _Evidence: `pin gate: wrong attempt #N`, `pin gate: cooldown start 30s`, `pin gate: cooldown expired`
      and the `settings gate:` equivalents._

## 4. Tests and build verification

- [x] 4.1 `./gradlew lint test` passes; report the exact counts.
      _Evidence: `./gradlew test` → `PinThrottleTest`: 8 tests, 0 failures, 0 errors. `./gradlew lint` →
      **11 errors, 30 warnings**, exit 1; the same 11 errors are byte-identical on `main` (verified by
      running lint on a pristine `main` checkout) and none are on lines this change touches. Clearing the
      pre-existing manifest / notification / translation findings is outside this change._
- [x] 4.2 `./gradlew assembleDebug` builds clean.
      _Evidence: `:app:assembleDebug` succeeded; `app/build/outputs/apk/debug/app-debug.apk` regenerated._

## 5. Version and docs (same pull request)

- [x] 5.1 Bump `app/build.gradle.kts` (the version authority): `versionCode = 30`,
      `versionName = "1.29"`.
      _Evidence: both values set in `defaultConfig`; the on-screen version comes from `versionName`._
- [x] 5.2 `README.md` features table: add the throttling row; mirror the same row in `README.ua.md`.
      _Evidence: one mirrored row in each README, version-tagged v1.29+._

## 6. Release (separate card — NOT in this pull request)

- [ ] 6.1 After the pull request is merged: tag `v1.29` on `main`, push the tag, confirm the GitHub
      Actions release published `tvapplock-release.apk` + `SHA256SUMS`. Post-approval work; the version
      source of truth is `app/build.gradle.kts`.
- [ ] 6.2 On the verification device, run the behaviour matrix (agent verification first, then the
      maintainer's on-device confirmation): 5 wrong → countdown; digits frozen during countdown; correct
      PIN after expiry unlocks; dismiss + re-raise shows the remaining cooldown; wrong attempts split
      across the two surfaces share the counter.
