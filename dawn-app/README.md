# Dawn for Android

An alarm clock with real alarms: they ring on the minute with the app closed, the screen off or the phone locked,
and come back after a restart. Its screens are `dawn/` (copied in at build time); the alarms themselves live natively.

- `native/` holds the alarm parts: `AlarmStore` (the list), `Scheduler` (Android's alarm clock alarm), `AlarmReceiver`,
  `RingService` (sound on the alarm volume, sunrise fade-in, vibration), `RingActivity` (the alarm screen over the lock
  screen: Snooze, Hold to dismiss, Solve to dismiss), `DawnWidget` (next alarm with an On/Off switch) and the bridge
  the screens use (`DawnPlugin`). Package: `io.github.jwillhub.dawn`.
- `scripts/patch-android.sh` adds those to the Android project Capacitor generates.
- `.github/workflows/dawn-app.yml` builds the APK and publishes it as the `dawn-latest` release:
  https://github.com/JWillHub/Claude-/releases/download/dawn-latest/dawn.apk
- Signed with the same private key as Lumen, so new versions install over old ones without losing alarms.
