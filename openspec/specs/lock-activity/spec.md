# lock-activity Specification

## Purpose
Surfaces recent lock activity on the main screen's status line so a parent can see, at a glance and from
across the room, whether someone tried the PIN while away — turning events the app already records into
parent-facing awareness and deterrence without changing any locking behaviour.

## Requirements

### Requirement: An activity line is shown below the lock-state line

The main status screen SHALL show a dedicated activity line below the existing lock-state line. The line
SHALL report the time of the most recent successful launch unlock and the number of failed PIN tries today,
for example `Last unlock: 18:42 · 2 failed tries today`. It SHALL be legible at the same distance as the
existing status block, consistent with the app's rule that lock state is readable from across the room. The
five existing status lines and the lock-state line SHALL remain unchanged.

#### Scenario: Activity is shown after events

- **WHEN** a blocked app was unlocked at 18:42 and 2 wrong PINs were entered earlier the same day
- **THEN** the activity line below the lock-state line reads `Last unlock: 18:42 · 2 failed tries today`

#### Scenario: The status block is otherwise untouched

- **WHEN** the main status screen is rendered with the activity line
- **THEN** the PIN, locked-apps, grace, service and lock-state lines keep their existing text and order

### Requirement: Failed tries are counted on both PIN surfaces for the current local day

The app SHALL maintain one persisted count of failed PIN tries for the current local calendar day. Every
wrong PIN verification against an existing PIN SHALL increment that count, at BOTH the app-launch gate and
the settings-entry check. A correct PIN SHALL NOT reset the count. The count MUST be persisted so it
survives process restart and reboot, and MUST NOT be derived by parsing the file log or by reusing the
consecutive wrong-PIN throttle counter.

#### Scenario: Wrong PIN at the launch gate

- **WHEN** a user enters a wrong PIN at the app-launch gate
- **THEN** the failed-tries-today count increases by one

#### Scenario: Wrong PIN at the settings gate

- **WHEN** a user enters a wrong PIN at the settings-entry check
- **THEN** the same failed-tries-today count increases by one

#### Scenario: Attempts split across surfaces add up

- **WHEN** 2 wrong PINs are entered at the launch gate and 1 at the settings gate on the same day
- **THEN** the activity line reports 3 failed tries today

#### Scenario: A correct PIN does not clear the daily count

- **WHEN** 3 wrong PINs are followed by a correct PIN on the same day
- **THEN** the failed-tries-today count stays 3

#### Scenario: Reboot preserves the count

- **WHEN** the device reboots after failed tries without the local day changing
- **THEN** the failed-tries-today count is unchanged after the reboot

### Requirement: The daily count resets when the local day changes

The failed-tries-today count SHALL be scoped to the local calendar day and SHALL reset to zero when the
local day rolls over. The reset SHALL take effect on the next status render even if the screen has been
open across midnight and no new attempt has occurred.

#### Scenario: Midnight rollover while the screen is open

- **WHEN** the count is 3 at 23:59 and the status screen is rendered again at 00:01 the next local day
- **THEN** the activity line reports 0 failed tries today

#### Scenario: A fresh day starts from zero

- **WHEN** the first wrong PIN of a new local day is entered
- **THEN** the count is 1, not the previous day's total plus one

### Requirement: Last unlock records the last successful launch-gate PIN

The app SHALL persist the wall-clock time of the most recent successful PIN verification on the app-launch
gate (opening a blocked app) and display it as a local time on the activity line. A correct PIN at the
settings-entry check SHALL NOT update it, and the no-PIN-set auto-accept path SHALL NOT record an unlock.

#### Scenario: A launch unlock is recorded

- **WHEN** a user enters the correct PIN at the app-launch gate and the blocked app opens
- **THEN** the activity line shows that moment's local time as the last unlock

#### Scenario: Settings unlock does not move the last unlock

- **WHEN** a user enters the correct PIN to open the settings screen after an earlier launch unlock
- **THEN** the activity line still shows the earlier launch unlock time

#### Scenario: A later launch unlock replaces the earlier one

- **WHEN** a second blocked app is opened with the correct PIN later the same day
- **THEN** the activity line shows the later time as the last unlock

### Requirement: The empty state is shown until there is activity

The app SHALL show the activity line even before any unlock or failed try has been recorded, using a
neutral placeholder for the last unlock and a count of zero. It MUST NOT crash or hide the line when no
state has been persisted yet.

#### Scenario: Fresh install with no events

- **WHEN** the app has never recorded a launch unlock or a failed try
- **THEN** the activity line shows a neutral "never" placeholder and 0 failed tries today

#### Scenario: First wrong try with no prior unlock

- **WHEN** a wrong PIN is entered before any successful launch unlock
- **THEN** the activity line shows the "never" placeholder and 1 failed try today

### Requirement: Recording activity is purely additive

Recording and displaying the daily count and last-unlock time MUST NOT change any locking, grace-period,
PIN, cooldown/backoff or overlay behaviour. The feature SHALL use persisted counters written at the
existing event sites, SHALL NOT parse the file log at render time, and SHALL add no new permissions,
screens or framework APIs (minSdk 21 holds).

#### Scenario: Locking behaviour is unchanged

- **WHEN** a blocked app is launched and a wrong or correct PIN is entered
- **THEN** the gate, grace, cooldown and overlay behave exactly as before; only the counters are updated

#### Scenario: No log parsing

- **WHEN** the activity line is rendered
- **THEN** its numbers come from persisted counters, not from reading tvlock.log
