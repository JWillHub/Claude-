# Glass Edge
Josh's own edge panel for his Galaxy S26 Ultra. A thin glowing line sits on the edge of the screen over every app; swipe in from it (or tap it) and a frosted glass panel slides out with favorite apps, people and quick tools. Native Android, no internet permission. "Glass Edge" is a placeholder name.

- `EdgeService` keeps the handle on screen (draw over other apps + a quiet foreground notification) and opens `Panel`, a floating glass window that blurs what's behind it where the phone allows.
- `MainActivity` is the settings page with the setup steps. `ShotService` is an optional accessibility service used only by the Screenshot tool.
- GitHub builds, tests on an emulator and publishes `edge-panel.apk` to the `edge-panel-latest` release on every push to main.
- Font: Manrope (SIL Open Font License, see `app/src/main/assets/manrope-OFL.txt`).
