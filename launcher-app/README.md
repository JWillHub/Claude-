# Tiles launcher for Android

Josh's own home screen app in the "Tiles v2" look: colored tiles with names over your own wallpaper, a clock,
a dock, pages, folders, an All apps sheet with search and groups, a Today panel of real Android widgets,
a wallpaper screen, and full launcher settings plus a hub that opens Android's own settings pages.
Its screens are `launcher/` (copied in at build time); the phone parts live natively in `native/`.

- `LauncherPlugin.java`: app list and icons, opening apps, app info and uninstall, Android settings pages and panels,
  status for tiles (next alarm, battery, notification dots), quick tiles, make-default (Android's home role box),
  wallpaper (pick, blur, set on home/lock/both, solid colors, daily shuffle), hidden-apps fingerprint lock, backups, updates.
- `MainActivity.java`: the home activity (HOME intent), drawn over the phone's wallpaper; passes bar sizes to the page.
- `TodayActivity.java`: the Today panel (swipe right on the first page). Hosts real widgets; hold one to resize, move or remove it.
- `BadgeListener.java`: notification counts for dots (needs notification access). `LockService.java`: double-tap to lock
  (needs the accessibility switch). On Android 13+ a downloaded app must first get "Allow restricted settings" in App info.
- `ShuffleReceiver.java` + `Wall.java`: wallpaper helpers and the "new picture every day" alarm.
- `.github/workflows/launcher-app.yml` builds the APK and publishes it as the `launcher-latest` release:
  https://github.com/JWillHub/Claude-/releases/download/launcher-latest/launcher.apk
- Signed with the same private key as Beam, Dawn and Car mode. Package: `io.github.jwillhub.tiles`.
