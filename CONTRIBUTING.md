# Contributing to TVlock (TV App Lock)

Thanks for wanting to improve this project. It is MIT-licensed and public, so please keep personal or
internal information out of issues, PRs and commits.

## Before you start

- Read [`AGENTS.md`](AGENTS.md). It covers the build, code conventions, TV/remote ergonomics, and the
  rules that apply to both human contributors and coding agents.
- For a bug or feature idea, open an issue first and describe the behaviour you expect. It saves you
  from writing a PR we have to reject on design grounds.

## Development workflow

1. Fork and branch from `main`.
2. Build and test locally:

       ./gradlew assembleDebug
       ./gradlew lint test

3. Keep the change focused, and make sure it works with a D-pad (many remotes have no digit keys).

## Behaviour changes need a spec

If your change alters observable behaviour — when the lock appears, how the PIN is handled, which apps
can be protected, permission or overlay behaviour — include an OpenSpec change alongside the code:

- Put it in `openspec/changes/<kebab-case-name>/` with `proposal.md`, `specs/<capability>/spec.md` and
  `tasks.md` (see `AGENTS.md` for the format rules).
- Ship the spec **in the same branch and pull request as the code change** — no spec-only PRs and no
  standalone spec commits pushed to `main` (every push to `main` runs CI).
- Validate before pushing:

      openspec validate <change-name> --strict

Small fixes — typos, refactors with no behaviour change, documentation — do not need one.

## Pull requests

- Describe what you changed and how you verified it. If you could not test on a device, say so.
- CI runs build and checks; make sure they pass.
- Releases are cut by the maintainer: version bump, tag `vX.Y`, then CI signs and publishes the APK.

## Things we will reject

- Secrets, keystores, or local configuration in the diff.
- Changes that break D-pad navigation, or that raise the effective minimum API without saying so.
- Device-specific hacks with no explanation.
