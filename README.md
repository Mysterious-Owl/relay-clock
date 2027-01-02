# Relay Clock

An Android alarm clock for people who need more than one alarm. Set a **series**, such as 5:00 to 8:00 AM with a ring every 10–15 minutes, and manage it as a single alarm. It also has a stopwatch, timers, a world clock and home screen widgets.

No ads, no accounts and no internet permission.

<p>
  <img src="docs/alarms.png" width="200" alt="Alarm list with a series from 5 to 8 AM and two single alarms">
  <img src="docs/all-off.png" width="200" alt="All alarms off until a chosen day, with a button to turn them back on">
  <img src="docs/series.png" width="200" alt="Series editor from 7:45 to 8:15 with a ring every 10 minutes">
  <img src="docs/dates.png" width="200" alt="Calendar with two dates picked for an alarm">
  <img src="docs/ringing.png" width="200" alt="Ringing screen with snooze, stop this one and hold to stop all">
  <img src="docs/widgets.png" width="200" alt="Quick alarm widget and time widget on the home screen">
  <br>
  <img src="docs/world.png" width="200" alt="World clock with an analogue face and three cities">
  <img src="docs/stopwatch.png" width="200" alt="Stopwatch with a dial and a lap table">
  <img src="docs/timer.png" width="200" alt="Timer with sliding hours, minutes and seconds, and saved timers">
</p>

## Features

**Alarm series**
- Choose a start time, then end the series at a set time or after a set number of rings.
- Use a fixed gap, or a random one that changes every day so you don't get used to it.
- See the ring times before you save, with the next one marked. Tap them for the full list.
- Repeat on days of the week, or pick exact dates from a calendar.

**Turning alarms off**
- Each upcoming alarm gets its own notification. Its buttons skip a ring or turn the alarm off, and each can be undone. Choose how early they appear, or turn them off.
- Press and hold an alarm to select several, then switch them on or off, or delete them.
- Skip only the next ring, or skip the rest of the day.
- Tap "Rings in…" and tap again to turn every alarm off until the end of tomorrow. Tap once more to turn them all off until you turn them back on. One tap on "Turn back on" brings back exactly the alarms that were on, and an alarm you add meanwhile still rings.
- While an alarm rings, stop that ring, or press and hold to stop all the remaining ones. A single alarm or the last ring of a series also needs a hold to stop, so a sleepy tap can't cancel your morning.

**Sounds**
- Pick a tone, a song or your call ringtone, or get a random one each time. Tick several, such as your ringtone and random alarm tones, and each ring picks from them.
- Build a sound library: choose which tones random alarms may use, and add your own songs.
- Optional slow fade-in and vibration. If a sound can't be played, a built-in tone rings instead.

**Widgets** (add them from Settings)
- **Quick alarm:** pick a start time, gap and number of alarms, then tap Set. They ring the next time that hour comes round and are deleted afterwards. Each ring uses your default alarm sound or your call ringtone, picked at random.
- **Alarms:** tap an alarm to switch it on or off.
- **Clock:** date, time with seconds and the next alarm, on a colour or picture of your choice.
- Timer, stopwatch and world clock.

**Everything else**
- Several timers at once and saved ones to start with a tap, a stopwatch with laps, and a world clock.
- Save stopwatch runs with a name, date and laps.
- Set defaults for new alarms in Settings.
- Works with apps that set alarms and timers through Android's standard intents.
- Light and dark themes, with optional wallpaper colours.

## Battery use

Nothing runs in the background. The app gives Android one wake-up time, for the next ring, and then stops. The upcoming alarm notification waits until the phone is already awake. There is no polling, no scheduled job and no permanent service. Ticking digits in widgets and notifications are drawn by Android itself.

## Install

You need Android 14 or newer.

1. On your phone, download the APK from the [latest release](https://github.com/Mysterious-Owl/relay-clock/releases/latest).
2. Open it, and allow your browser or file manager to install unknown apps if Android asks.

Each release also includes a SHA-256 checksum, so you can check the download.

### Build from source

1. Install [Android Studio](https://developer.android.com/studio), including Android SDK 37.
2. Clone this repository and open it in Android Studio once, so it creates `local.properties`.
3. Connect your phone with USB debugging on, then run:

```bash
./gradlew :app:assembleRelease
adb install app/build/outputs/apk/release/app-release.apk
```

The command line needs `JAVA_HOME` set to JDK 17 or newer. Your own builds are signed with your local debug key, so Android won't install them over the downloaded version. Uninstall that first, which also deletes its alarms.

### First run

The app shows a card for each setting that could stop an alarm from ringing properly. Allow them all:

| Permission | Why |
|---|---|
| Notifications and full-screen alarms | Show the ringing screen |
| Appear on top | Keep the Stop button visible when another app, such as an always-on display, covers the lock screen |
| Ignore battery optimisation | Stop the phone from putting the app to sleep |

## Limits

- An alarm can't ring while the phone is powered off. If the phone starts again within 10 minutes of a missed ring, it rings then. After that you get a "missed alarm" notification.
- Force-stopping the app cancels its alarms until you open it again.
- When you're already using the phone, an alarm appears as a banner instead of a full screen. This is standard Android behaviour.

## Status

This is an early version. Single alarms, snooze and timers have been tested on a Galaxy S25 with Android 17. Series, the sound library and the alarm, timer and stopwatch widgets have been tested on an emulator. Keep a backup alarm until you trust it on your own phone.

## How it works

Kotlin and Jetpack Compose, with no database or dependency injection.

| Path | Contents |
|---|---|
| `core/Alarm.kt` | Ring-time calculations in plain Kotlin, covered by unit tests |
| `core/Clock.kt` | Every state change goes through here, which saves it and schedules the next wake-up |
| `core/Store.kt` | Saved state, readable after a reboot before the phone is unlocked |
| `ring/` | The ringing service, screen and sounds |
| `widget/`, `ui/` | Widgets and app screens |

Run the tests with `./gradlew :app:testDebugUnitTest`.

## Licence

[MIT](LICENSE)
