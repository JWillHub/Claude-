# Darts for Android

A scorekeeper for 300 (or 301, 501) down to exactly 0, three darts a turn, 1 v 1 or teams of 2. Any segment can
finish; going past 0 is a bust and the turn's darts don't count. It is built around Josh's dartboard, kept exactly as
he sent it (look, colors, ring sizes and touch behavior). Pure look: black, big thin numbers in round score rings, champagne for the player up.

- Screens: `darts/` (copied in at build time), so the app and the web version always match.
- Web version: https://jwillhub.github.io/Claude-/darts/
- `.github/workflows/darts-app.yml` plays a game in Chrome at phone size (`test/web.mjs`), builds the APK, publishes it
  as the `darts-latest` release, then opens it on an emulator for screenshots:
  https://github.com/JWillHub/Claude-/releases/download/darts-latest/darts.apk
- Signed with the same private key as Lumen, Dawn and Ledger. Package: `io.github.jwillhub.darts`.
- The game in progress is saved on the phone, so closing the app doesn't lose it.
