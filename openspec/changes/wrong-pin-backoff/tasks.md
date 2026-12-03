# Tasks: Wrong-PIN backoff on the PIN gate

Implementation happens on a feature branch with a pull request. Section 6 is release work and belongs to a
separate card — it is listed here only to name the version authority and the on-device matrix.

## 1. Persist the attempt state

- [ ] 1.1 Add `pinFailedAttempts()` / `setPinFailedAttempts(Int)` and `pinCooldownUntil()` /
      `setPinCooldownUntil(Long)` to `Prefs.kt` (existing SharedPreferences).
- [ ] 1.2 Extract the throttle rule into a small testable helper (wrong count → cooldown decision, reset
      only on success) and unit-test it: attempts 1–4 no cooldown, 5th wrong starts 30 s, expiry does not
      reset the counter, each further wrong starts a fresh 30 s, success resets to 0.

## 2. Throttle both verification surfaces

- [ ] 2.1 `PinActivity.checkPin()`: on wrong verification increment the counter and log the attempt; on
      the 5th consecutive wrong set the cooldown deadline (+30 s); on every further wrong set a fresh
      deadline (+30 s).
- [ ] 2.2 While a cooldown is active, ignore digit input in `feed()` and show a live countdown (seconds)
      on the existing display line; on expiry restore normal entry and log the expiry.
- [ ] 2.3 On correct verification reset the counter to 0 and keep today's accept path unchanged
      (`onUnlocked()`, toast, `finish()`).
- [ ] 2.4 `MainActivity.confirmPin()` in `verifyMode`: apply the same shared counter, cooldown freeze and
      countdown on the status line; the PIN-setup branch (`verifyMode = false`) stays unthrottled.
- [ ] 2.5 On activity (re)create, read the persisted deadline and resume the countdown if a cooldown is
      still active — no state may live only in memory.

## 3. Strings and logging

- [ ] 3.1 Add the cooldown/countdown strings (with `%d` seconds) to `res/values/strings.xml` only —
      default locale, no invented translations (repo policy).
- [ ] 3.2 Append wrong-attempt (with count), cooldown-start and cooldown-expiry events to the existing
      `FileLogger` log.

## 4. Tests and build verification

- [ ] 4.1 `./gradlew lint test` passes; report the exact counts.
- [ ] 4.2 `./gradlew assembleDebug` builds clean.

## 5. Version and docs (same pull request)

- [ ] 5.1 Bump `app/build.gradle.kts` (the version authority): `versionCode = 30`,
      `versionName = "1.29"`.
- [ ] 5.2 `README.md` features table: add the throttling row; mirror the same row in `README.ua.md`.

## 6. Release (separate card — NOT in this pull request)

- [ ] 6.1 After the pull request is merged: tag `v1.29` on `main`, push the tag, confirm the GitHub
      Actions release published `tvapplock-release.apk` + `SHA256SUMS`. Post-approval work; the version
      source of truth is `app/build.gradle.kts`.
- [ ] 6.2 On the verification device, run the behaviour matrix (agent verification first, then the
      maintainer's on-device confirmation): 5 wrong → countdown; digits frozen during countdown; correct
      PIN after expiry unlocks; dismiss + re-raise shows the remaining cooldown; wrong attempts split
      across the two surfaces share the counter.
