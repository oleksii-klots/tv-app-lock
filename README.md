<div align="center">

# 🔒 TV App Lock

**English** · [Українською](README.ua.md)

**Put a PIN on any app on your Android TV. Built for parents.**
No root. No cloud. No ads. No tracking.

[![License: MIT](https://img.shields.io/badge/License-MIT-2563eb)](LICENSE)
[![Release](https://img.shields.io/github/v/release/oleksii-klots/tv-app-lock?label=release)](https://github.com/oleksii-klots/tv-app-lock/releases/latest)
[![Build](https://img.shields.io/github/actions/workflow/status/oleksii-klots/tv-app-lock/ci.yml?branch=main&label=build)](https://github.com/oleksii-klots/tv-app-lock/actions)
![Android](https://img.shields.io/badge/Android%20TV-6.0%2B%20(API%2021)-3DDC84?logo=android&logoColor=white)
![Offline](https://img.shields.io/badge/works-offline-059669)
![Size](https://img.shields.io/badge/APK-~0.8%20MB-7c3aed)

</div>

> ## 👪 For parents, first and foremost
> This app exists for one everyday situation: the family TV, a curious kid, and
> apps you don't want opened unsupervised. Everything in it is designed around
> that: a simple 4-digit PIN typed with the living-room remote, a per-app
> switch, a grace window you control, and zero accounts, servers or telemetry.
> It is **child resistance**, not security: think "keep a 5-year-old out of
> YouTube", not "protect state secrets". A determined adult with the remote can
> undo it in Settings — deliberately so, there are no dark patterns to fight.

TV App Lock watches which app is on the foreground of your Android TV and puts
a 4-digit PIN gate on top of the apps you choose — SmartTube, YouTube, Lampa,
whatever you want to keep behind a password. Built for a real living-room
remote: everything is operated with the D-pad.

## How it works

- A tiny foreground service polls the system usage stats every 250 ms.
- When a **locked app enters the foreground**, the launcher is parked to Home
  and a PIN screen is raised over it.
- Correct PIN → you land **inside the app**, and a configurable *grace period*
  (0–60 min or "until reboot") decides how long re-entries stay unlocked.
- A watchdog re-arms the gate if Android silently refuses the overlay launch,
  and an alarm keep-alive resurrects the service if the firmware kills it.
- Everything is local. No network permission at all.

### Why not an accessibility service?

Accessibility-based app lockers (most of the Play Store ones) intercept window
events, but on Android TV they globally change how the remote's OK button is
delivered — short taps start opening the long-press context menu in the
launcher. TV App Lock deliberately uses polling instead of accessibility: zero
interference with input, at the cost of a ~0.5 s window between an app's icon
and the gate appearing.

## Features

| | |
|---|---|
| 🔢 PIN | 4 digits, typed with the remote, auto-saves |
| 🔒 Settings PIN-gated | opening the app asks for the current PIN before any change (v1.27+) |
| 🛡️ No PIN brute force | 5 wrong PINs → 30 s cooldown with a visible countdown (v1.29+) |
| 📱 App picker | pick any app visible on the TV home screen (LAUNCHER + LEANBACK_LAUNCHER) |
| ⏱️ Grace period | 0 / 5 / 15 / 30 / 60 min / until reboot, cycled from the UI |
| 🌙 Relock on sleep | the screensaver starting, or 60 s of screen-off, ends the grace period (v1.30+) |
| 👀 Failed-attempt visibility | the status line shows the last unlock time and the day's failed PIN tries (v1.31+) |
| 🔓 State visible | the main screen always shows whether the lock is armed or open |
| ♻️ Survives reboot | boot receiver + keep-alive; no root needed |
| 🌍 UI | English & Ukrainian |

## Requirements

- Android TV 6.0+ (API 21), tested on Android 14
- A PC with ADB is optional — only the fallback install/permission path needs it

## Install

**1. Get the APK.** Download `tvapplock-release.apk` from the
[latest release](https://github.com/oleksii-klots/tv-app-lock/releases/latest)
and verify it against `SHA256SUMS.txt` (optional).

**2. Install it.** Any sideload route works:
- *Without a PC* — copy the APK to a USB stick (or use any downloader /
  file-manager app), open it on the TV and allow "Unknown sources" when
  prompted.
- *Via ADB* (guaranteed on every firmware) — enable ADB debugging on the TV
  (Settings → Device preferences → USB debugging; on some builds you must
  first tap "Build version" 7 times in About), then from any computer on the
  same network:

```bash
adb connect <TV_IP>:5555
adb install tvapplock-release.apk
```

**3. Grant the two permissions the locker needs (one-time).**
- *Usage Access* — open **TV App Lock** and press the permission button; it
  opens the system screen where you enable "Usage access" for the app.
  Without it the service cannot see which app is in the foreground.
- *Display over other apps* — Settings → Apps → Special access → Display over
  other apps → **TV App Lock**. Without it the PIN screen still works, but the
  instant blackout overlay is skipped.

If those Settings screens are missing on your firmware, grant both via ADB:

```bash
adb shell appops set com.alexk.tvlock GET_USAGE_STATS allow
adb shell appops set com.alexk.tvlock SYSTEM_ALERT_WINDOW allow
```

**4. Open TV App Lock on the TV** → *Set PIN* → pick the apps to lock. The
guardian service starts by itself and survives reboots — no extra steps.
From v1.27 on, reopening the app asks for the current PIN first.

## Known limitations (honest list)

- **~0.5 s race**: polling is not a hook. The locked app may show its first
  frame before the gate rises. Without root/system signature this is not
  solvable completely.
- **Bypassable by anyone who can reach Settings**: disabling Usage Access or
  force-stopping the app lifts the lock. This is child resistance (4–10 y.o.),
  not security against a determined adult.
- **Grace period is a tradeoff**: `0` (ask every time) is the safest; longer
  windows leave the door open for everyone, not just for you.
- The PIN is stored locally, hashed only by SharedPreferences — fine for a
  family TV, never reuse a real password.

## Build from source

Requires JDK 17 and an Android SDK with platform 34 (or just Docker):

```bash
./gradlew assembleRelease            # with env vars RELEASE_KEYSTORE, RELEASE_STORE_PASSWORD, ...
# or fully containerized:
docker build -t tvlock-build .
docker run --rm -v $PWD:/project -v $PWD/.android:/root/.android \
  -v $PWD/secrets:/secrets tvlock-build \
  ./gradlew assembleRelease
```

## Contributing

Development-oriented material lives here (English):

- **[AGENTS.md](AGENTS.md)** — build and test commands, code conventions, TV/remote focus rules,
  localization policy, and the rules for both human contributors and coding agents.
- **[CONTRIBUTING.md](CONTRIBUTING.md)** — branch/PR workflow, what CI checks, and what gets rejected.
- **OpenSpec** (`openspec/`) — the documented behaviour contract. If your change alters observable
  behaviour, add a change proposal under `openspec/changes/<name>/` and validate it with
  `openspec validate <name> --strict`.

## Privacy

The app requests no internet permission. The usage-stats permission is used
solely to determine the foreground app, locally and in real time. Nothing ever
leaves the device.

## License

[MIT](LICENSE)
