# Car mode for Android

A voice-first driving screen for a phone in a dash mount (landscape): one big talk button, Home / Work / School
buttons, new texts read out loud, the music that's playing, and a Claude live button. Its screens are `car-mode/`
(copied in at build time); the phone parts live natively in `native/`.

- `CarPlugin.java`: listening (Android's speech recognizer), talking (text-to-speech), Google Maps directions,
  music controls and play-by-name, calls (after a spoken yes), texts, the car's Bluetooth settings, and Claude.
- `TextListener.java`: with notification access on, it sees new texts (and their Reply button) and the music that's
  playing. Nothing is saved; texts stay in memory only.
- `CarConnectReceiver.java` + `CarLauncher.java`: when the car's Bluetooth connects (the device picked in settings,
  or any device with "Kia" in its name), Car mode opens. That needs "Appear on top"; a notification is the fallback.
- Claude live: Claude has no public link into its voice chat. The button tries Claude's assistant screen
  (Android's assist action aimed at the Claude app), then its voice-command screen, then opens the Claude app.
- `.github/workflows/car-mode-app.yml` builds the APK and publishes it as the `car-mode-latest` release:
  https://github.com/JWillHub/Claude-/releases/download/car-mode-latest/car-mode.apk
- Signed with the same private key as Beam and Dawn. Package: `io.github.jwillhub.carmode`.
