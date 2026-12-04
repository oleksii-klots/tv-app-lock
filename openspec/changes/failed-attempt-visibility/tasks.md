# Tasks: Failed-attempt visibility on the status line

Implementation happens on the feature branch `feat/failed-attempt-visibility` with a pull request into
`main`. The OpenSpec change is already authored and committed on this branch. Section 6 is release work and
belongs to separate cards — listed here only to name the version authority and the on-device matrix.

## 1. Persist the activity state

- [x] 1.1 Add to `Prefs.kt` (existing SharedPreferences): `activityFailedDay()` / `setActivityFailedDay(String)`,
      `activityFailedToday()` / `setActivityFailedToday(Int)`, `activityLastUnlock()` /
      `setActivityLastUnlock(Long)`; plus a `lockActivityState()` / `setLockActivityState(...)` pair that
      reads/writes all three together. Keys: `activity_failed_day`, `activity_failed_today`,
      `activity_last_unlock` (defaults `""` / `0` / `0L`).
      _Evidence: keys present in `Prefs.kt`; no other Prefs behaviour changes._ Done: all three getter/setter
      pairs plus `lockActivityState()` / `setLockActivityState()` added under `activity_failed_day` /
      `activity_failed_today` / `activity_last_unlock`; existing Prefs methods untouched.
- [x] 1.2 Add a pure, JVM-testable rule object `LockActivityStats.kt` (`State(failedDay, failedToday,
      lastUnlock)`, `normalize(state, now, zone)`, `onWrongAttempt(state, now, zone)`,
      `onLaunchUnlock(state, now, zone)`), using `java.util.Calendar` / `SimpleDateFormat("yyyyMMdd")` for
      the local day key. `now` and the timezone are injected parameters so the day boundary is testable.
      _Evidence: `LockActivityStats.kt` + `app/src/test/java/com/alexk/tvlock/LockActivityStatsTest.kt`._ Done:
      `State(failedDay, failedToday, lastUnlock)` with `normalize` / `onWrongAttempt` / `onLaunchUnlock`; local
      `yyyyMMdd` key via `SimpleDateFormat` + injected `TimeZone`, `now` injected; 10 JVM tests.

## 2. Feed the counters at the existing events

- [x] 2.1 `PinActivity.registerWrongAttempt()`: persist `LockActivityStats.onWrongAttempt(...)` (daily
      count +1). Hook the existing wrong-PIN site; do not change the cooldown/throttle logic.
      _Evidence: the daily state is written in `registerWrongAttempt()` alongside the
      existing throttle update._ Done: `LockActivityStats.onWrongAttempt(...)` persisted immediately after the
      unchanged `PinThrottle` update.
- [x] 2.2 `MainActivity.registerWrongVerify()`: persist `LockActivityStats.onWrongAttempt(...)` at the
      existing wrong-PIN site; cooldown logic unchanged.
      _Evidence: the daily state is written in `registerWrongVerify()`._ Done: same
      `LockActivityStats.onWrongAttempt(...)` hook; cooldown logic unchanged.
- [x] 2.3 `PinActivity.checkPin()` success branch (correct PIN against an existing PIN, i.e. the launch
      unlock): persist `LockActivityStats.onLaunchUnlock(...)` (set `lastUnlock = now`). Leave `onUnlocked()`,
      the toast and `finish()` untouched. Do NOT hook the settings-gate success branch or the empty-PIN
      auto-accept branch.
      _Evidence: `lastUnlock` is set only in `PinActivity.checkPin()`'s success branch._ Done: guarded by
      `expected.isNotEmpty()`, so settings success and the no-PIN auto-accept never call `onLaunchUnlock`.

## 3. Render the activity line

- [x] 3.1 Add a dedicated `TextView` `@+id/activity_text` below `@+id/status_text` in
      `res/layout/activity_main.xml` (same legibility as the status block, e.g. 15–16sp).
      _Evidence: `activity_text` view present; the five `status_fmt` lines and the lock-state line are
      unchanged._ Done: 15sp `activity_text` added below `status_text`; `status_text` and `status_fmt` untouched.
- [x] 3.2 In `MainActivity.updateStatus()`, read `prefs.lockActivityState()`, apply
      `LockActivityStats.normalize(state, now, zone)` (so a midnight rollover self-corrects), format the
      last-unlock time with `android.text.format.DateFormat.getTimeFormat(this)` (neutral "never" when 0),
      and set `activity_text` from one default-locale format string. Do not touch `statusText`.
      _Evidence: `updateStatus()` populates `activity_text`; `status_fmt` rendering unchanged._ Done: reads and
      normalizes `prefs.lockActivityState()`, renders `DateFormat.getTimeFormat(this)` or `activity_never`;
      `statusText` untouched.
- [x] 3.3 Add the format string(s) to `res/values/strings.xml` (default, English) with `tools:ignore` for
      the `%d` phrase, AND the maintainer-supplied Ukrainian translations to `res/values-uk/strings.xml`
      (`activity_fmt`, `activity_never`, `pin_cooldown_fmt`) so the status screen never mixes English into
      an otherwise Ukrainian UI. AGENTS.md: no machine-invented translations.
      _Evidence: `activity_fmt` / `activity_never` in `values/strings.xml`; Ukrainian counterparts for
      `activity_fmt`, `activity_never`, `pin_cooldown_fmt` in `values-uk/strings.xml`._ Done: added after
      the v1.31 device test exposed the English fallback.

## 4. Tests and build verification

- [x] 4.1 Unit-test `LockActivityStats` on the JVM: same-day increment, correct PIN does not reset the
      daily count, midnight rollover resets to 0 on normalize and on increment, `lastUnlock` set by
      `onLaunchUnlock`, empty state. The helper is surface-agnostic — every wrong-PIN site calls it once.
      Report the exact test count.
      _Evidence: `./gradlew test` → N tests, 0 failures._ Done: 26 tests, 0 failures — `LockActivityStatsTest`
      10, `IdleRelockTest` 8, `PinThrottleTest` 8.
- [x] 4.2 `./gradlew lint test` and `./gradlew assembleDebug`; report exact counts. Lint is expected to
      show the SAME pre-existing 11 errors / 30 warnings as a pristine `main` — confirm none are on lines
      this change touches; do not fix pre-existing findings.
      _Evidence: lint counts, `:app:assembleDebug` succeeded._ Done: lint 11 errors / 30 warnings, identical to
      pristine main, none on new code; `:app:assembleDebug` succeeded (`app-debug.apk`). `lint` still exits 1
      on the pre-existing 11 errors, exactly as on main.
- [x] 4.3 `openspec validate failed-attempt-visibility --strict` prints "is valid".
      _Evidence: validation output._ Done: `Change 'failed-attempt-visibility' is valid`.

## 5. Version and docs (same pull request)

- [x] 5.1 Bump `app/build.gradle.kts` (version authority): `versionCode = 32`, `versionName = "1.31"`.
      _Evidence: both values in `defaultConfig`._ Done: versionCode 32 / versionName "1.31".
- [x] 5.2 `README.md` features table: add
      `| 👀 Failed-attempt visibility | status line shows the last unlock time and the day's failed PIN tries (v1.31+) |`;
      mirror one row in `README.ua.md` (UA wording maintainer-adjustable).
      _Evidence: one mirrored row in each README, version-tagged v1.31+._ Done:
      `👀 Failed-attempt visibility` (EN) / `👀 Видимість невдалих спроб` (UA).

## 6. Release (separate cards — NOT in this pull request)

- [ ] 6.1 Pre-merge device test (`worker-gate`, BLOCKED until install-allowed): build a LOCAL release APK
      with the CI key, verify signer parity, `adb install -r` on RT-G2, run the activity-line behaviour
      matrix (agent first, then maintainer).
- [ ] 6.2 After the PR is merged + both tests pass: tag `v1.31` on `main`, push, confirm the GitHub Actions
      release published `tvapplock-release.apk` + `SHA256SUMS`, install the GitHub-release asset on RT-G2.
      Post-approval work; version source of truth is `app/build.gradle.kts`.
