# AGENTS.md — TVlock (TV App Lock)

This file is for both human contributors and coding agents. It is **public**: keep private information
— internal hosts, devices, credentials, or personal workflow — out of this repository.

## What this app is

An Android TV app locker. You pick apps to protect; opening one requires a PIN. One codebase serves
both Google TV and plain Android TV devices.

## Requirements

- JDK 17
- Android SDK 34
- Docker (optional, for a reproducible build environment — see the root `Dockerfile`)

## Build and test

    ./gradlew assembleDebug         # debug APK
    ./gradlew assembleRelease       # release APK (unsigned unless a keystore is provided)
    ./gradlew lint test             # checks and unit tests

## Code conventions

- Kotlin, Java 17, `minSdk 21`, `targetSdk`/`compileSdk` 34, Gradle Kotlin DSL (`app/build.gradle.kts`).
- **minSdk is 21, but most dev devices are API 34.** Audit every framework call against API 21, not
  against the device you are testing on. Example: `AppOpsManager.unsafeCheckOpNoThrow` is API 29+ and
  throws `NoSuchMethodError` on older devices — an `Error`, so `catch (Exception)` will not catch it.
  Prefer the older API (`checkOpNoThrow`) or `catch (Throwable)`.
- Keep device-specific behaviour behind an explicit, documented check; do not fork logic per device
  silently.

## TV and remote ergonomics

Everything focusable must work with a D-pad, and some remotes have no digit keys. When adding a screen,
overlay or custom view:

- State the focus policy explicitly. For overlays: block descendant focus on the content behind
  (`FOCUS_BLOCK_DESCENDANTS`), make the overlay's scroll container non-focusable while open, and
  save/restore focus when showing and hiding it. Without this, D-pad traversal interleaves the overlay
  with the background controls.
- Do not assume touch input exists.

## Strings and localization

- User-facing strings live in `res/values*/strings.xml`.
- Do not invent translations. If you add a string, add it in the default locale and say so in the PR; a
  maintainer or translator will handle the rest.

## Changing behaviour

If your change alters **observable behaviour** (locking rules, PIN handling, app selection,
permissions, overlay behaviour), include an OpenSpec change:

1. Add `openspec/changes/<kebab-case-name>/` with `proposal.md`, `design.md` if non-trivial,
   `specs/<capability>/spec.md`, and `tasks.md`.
2. Carry those files **in the same feature branch and pull request as the code change**. Never push them
   to `main` as standalone commits and never open a spec-only PR: every push to `main` runs CI, and the
   maintainer's free GitHub plan has limited runner minutes.
3. Requirements use SHALL/MUST, and each needs at least one `#### Scenario:` block.
4. Validate locally: `openspec validate <change-name> --strict`.
5. A maintainer archives the change after release.

See `CONTRIBUTING.md` for the pull-request process.

## Pull requests

- One change per PR; keep it reviewable.
- Say what you verified and how (build output, tests, device checks). If you could not verify something,
  say so plainly rather than implying you did.
- Never commit secrets, keystores, or local configuration.
