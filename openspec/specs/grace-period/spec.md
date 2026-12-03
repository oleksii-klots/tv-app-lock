# grace-period Specification

## Purpose
An unlock is granted for the current viewing session: when the TV sleeps or the screensaver starts, the
grace period ends and every blocked app asks for the PIN again.

## Requirements

### Requirement: Screensaver start ends the grace period immediately

When the system reports that the screensaver (dream) has started, the app SHALL clear the active grace
period immediately. Clearing SHALL NOT be debounced and SHALL apply regardless of the current screen power
state. Clearing SHALL be written to persisted state and SHALL take effect for the running lock service in
the same moment — no grace window may survive in memory while persisted state says it is gone.

#### Scenario: Dream starts during an active grace

- **WHEN** a 30-minute grace is active and the screensaver starts
- **THEN** the grace period is cleared, and launching a blocked app afterwards asks for the PIN

#### Scenario: Dream starts with no active grace

- **WHEN** the screensaver starts and no grace period is active
- **THEN** no state changes and the app keeps behaving exactly as before

### Requirement: A screen that stays off for 60 continuous seconds ends the grace period

The app SHALL record when the screen turns off and SHALL clear the grace period once the screen has been
off continuously for at least 60 seconds. The off duration SHALL be measured with a monotonic clock
(`SystemClock.elapsedRealtime()`). A screen-off window shorter than 60 seconds MUST NOT clear the grace
period.

#### Scenario: Long screen-off clears the grace

- **WHEN** the screen stays off for 90 seconds during an active grace
- **THEN** the grace period is cleared and a blocked app asks for the PIN after wake

#### Scenario: Momentary blanking keeps the grace

- **WHEN** the screen is off for 20 seconds (HDMI-CEC input switch) during an active grace
- **THEN** the grace period is preserved and the remaining grace time is unchanged on wake

#### Scenario: The clear happens once per idle episode

- **WHEN** the screen stays off for a whole night
- **THEN** exactly one clear is applied and exactly one clear event is logged for that episode

#### Scenario: Clear applies without a screen-on signal

- **WHEN** the screen has been off for 60 seconds and no screen-on signal has been delivered
- **THEN** the grace period is cleared anyway, evaluated from the service's poll loop

#### Scenario: Suspended device still counts as idle

- **WHEN** the device suspends mid-episode and wakes after 10 minutes
- **THEN** the measured off duration includes the suspended time, so the grace period is cleared

### Requirement: Every grace mode is cleared, including "until reboot"

Idle clearing SHALL apply to all grace values — `0`, `5`, `15`, `30`, `60` minutes and `-1` (until
reboot). The "until reboot" mode SHALL end at sleep or screensaver start like any other mode; only a real
reboot keeps the semantics already implemented by `BootReceiver`.

#### Scenario: Until-reboot grace ends at sleep

- **WHEN** grace is set to "until reboot" and the TV sleeps for longer than 60 seconds
- **THEN** the grace period is cleared and a blocked app asks for the PIN after wake

### Requirement: A blocked app already in the foreground is re-gated on wake

When an idle clear has happened and a blocked app is still in the foreground once the screen is
interactive again, the app SHALL raise the PIN gate without waiting for a new foreground-change event from
`UsageStats`. This re-gate SHALL NOT fire while a valid grace period is active, and SHALL NOT fire for a
non-blocked foreground app.

#### Scenario: Wake into a blocked app after an idle clear

- **WHEN** grace was cleared by sleep and a blocked app is still in the foreground on wake
- **THEN** the PIN gate is raised without requiring a new foreground-change event

#### Scenario: Wake into a blocked app inside a valid grace

- **WHEN** the screen was off for less than 60 seconds and a blocked app is in the foreground on wake
- **THEN** no gate is raised and the remaining grace continues

#### Scenario: Wake into a non-blocked app

- **WHEN** grace was cleared by sleep and a non-blocked app is in the foreground on wake
- **THEN** no PIN gate is raised

### Requirement: Idle-clear events are recorded in the file log

The app SHALL append an entry to its existing file log (`FileLogger`) for every dream-start clear, every
screen-off clear (including the measured off duration) and every screen-on that resolved an episode below
the threshold without clearing.

#### Scenario: Cleared episode is logged

- **WHEN** the screen stays off for 90 seconds and the grace period is cleared
- **THEN** the file log contains a screen-off clear entry with the measured off duration

#### Scenario: Kept episode is logged

- **WHEN** the screen is off for 20 seconds and the grace period is kept
- **THEN** the file log contains an entry recording that the episode was below the threshold

### Requirement: Idle detection stays inside existing permissions and API level

Idle detection SHALL use only public APIs available at `minSdk 21` and SHALL add no permissions. Screen
on/off signals SHALL be registered dynamically from the lock service — manifest-declared receivers do not
receive them. The screensaver and screen-off paths SHALL be independent.

#### Scenario: Receiver registration fails

- **WHEN** registering the idle receiver throws
- **THEN** the service keeps running with today's behaviour and no grace is cleared by the failure

#### Scenario: A device never sends screensaver broadcasts

- **WHEN** a device never delivers screensaver broadcasts but does deliver screen off/on
- **THEN** the screen-off path still clears the grace period after 60 seconds

#### Scenario: A resolve error never clears grace

- **WHEN** resolving an idle episode throws
- **THEN** the service keeps running and no grace is cleared by the error itself
