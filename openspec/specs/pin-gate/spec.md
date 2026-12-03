# pin-gate Specification

## Purpose
Throttles wrong PIN guesses on every verification surface so a 4-digit PIN cannot be brute-forced, while
never blocking or slowing a correct unlock beyond a bounded, visible countdown.

## Requirements

### Requirement: The 5th consecutive wrong PIN starts a visible cooldown

The app SHALL count consecutive wrong PIN verification attempts against an existing PIN. On the 5th
consecutive wrong attempt the app SHALL start a cooldown of 30 seconds. During the cooldown the app SHALL
ignore all digit input and SHALL display a countdown of the remaining time on the entry screen. The
throttle MUST NOT be a silent refusal: the countdown SHALL be visible at all times while the cooldown is
active. The PIN setup flow (saving a new PIN) SHALL NOT be throttled.

#### Scenario: Fifth wrong attempt starts the cooldown

- **WHEN** a user enters 5 consecutive wrong PINs at a verification surface
- **THEN** a 30-second cooldown starts, digit input is ignored, and a countdown of the remaining seconds
  is displayed on the entry screen

#### Scenario: Digits are ignored during the cooldown

- **WHEN** the user presses digit keys while a cooldown is active
- **THEN** the entry buffer does not change and the countdown continues to be displayed

#### Scenario: Cooldown expiry restores entry

- **WHEN** the countdown reaches zero
- **THEN** normal PIN entry is re-enabled and the message line returns to its usual prompt

#### Scenario: PIN setup is not throttled

- **WHEN** a user saves a new PIN through the setup flow
- **THEN** no attempt counting or cooldown applies

### Requirement: Every further wrong attempt costs a new cooldown

After the 5th consecutive wrong attempt, every further wrong attempt SHALL immediately start a new
30-second cooldown. The attempt counter MUST NOT reset when a cooldown expires. The cooldown duration
SHALL be a fixed 30 seconds and SHALL NOT escalate.

#### Scenario: Sixth wrong attempt re-arms the cooldown

- **WHEN** the cooldown from the 5th wrong attempt expires and the user enters another wrong PIN
- **THEN** a new 30-second cooldown starts immediately

#### Scenario: Brute-force cost

- **WHEN** an attacker guesses wrong for N attempts beyond the 5th
- **THEN** each of those attempts costs at least 30 seconds, so enumerating all 10,000 combinations takes
  on the order of hundreds of hours of continuous guessing

### Requirement: Attempt state survives recreation and restart

The attempt counter and the cooldown deadline SHALL be persisted in the app's SharedPreferences, and SHALL
survive the gate being dismissed and re-raised, the activity being recreated, the process being restarted
and the device being rebooted. The attempt counter SHALL reset to zero only after a successful PIN
verification.

#### Scenario: Re-entering the gate does not reset the counter

- **WHEN** 3 wrong PINs were entered, the gate is dismissed and the gate is raised again
- **THEN** the counter still holds 3, and 2 further wrong attempts start the cooldown

#### Scenario: Cooldown survives recreation

- **WHEN** the gate is dismissed and re-raised while a cooldown is active
- **THEN** the remaining cooldown time is displayed and digit input stays ignored until it expires

#### Scenario: Reboot does not reset the counter

- **WHEN** the device reboots after wrong attempts without a successful unlock
- **THEN** the counter and any active cooldown deadline are unchanged after the reboot

### Requirement: A correct PIN unlocks whenever no cooldown is active

A correct PIN SHALL be accepted immediately and unlock the surface whenever no cooldown is active,
including after wrong attempts below the threshold and after a cooldown expires. While a cooldown is
active the wait SHALL be bounded by the remaining countdown; the throttle MUST NOT block a valid unlock
indefinitely.

#### Scenario: Correct PIN after sub-threshold wrong attempts

- **WHEN** 4 wrong PINs were followed by the correct PIN
- **THEN** the surface unlocks immediately and the attempt counter resets to zero

#### Scenario: Correct PIN after a cooldown

- **WHEN** the cooldown expires and the user enters the correct PIN
- **THEN** the surface unlocks immediately

### Requirement: One counter covers every verification surface

All PIN verification surfaces — the app-launch gate and the settings-entry check — SHALL share one attempt
counter and one cooldown. A wrong attempt on any surface SHALL count against the same total.

#### Scenario: Wrong attempts split across surfaces

- **WHEN** 3 wrong PINs are entered at the app-launch gate and 2 wrong PINs at the settings-entry check
- **THEN** the 5th wrong attempt starts the 30-second cooldown on the surface where it happened

### Requirement: Throttle events are recorded in the file log

The app SHALL append an entry to its existing file log for every wrong attempt (with the running count),
for every cooldown start and for every cooldown expiry.

#### Scenario: Cooldown sequence is logged

- **WHEN** the 5th wrong attempt starts a cooldown and the cooldown later expires
- **THEN** the file log contains a wrong-attempt entry with count 5, a cooldown-start entry and a
  cooldown-expiry entry
