# UA Call-in for Android

The daily call-in list for the UA testing site. Clients are added by first name and last initial, with their district
and monthly test count (Kansas is always 2; Missouri is set per client). Each week it plans who tests and puts each on a random Monday to Thursday, spread evenly across the days, never
calls anyone twice in a week, skips anyone done for the month, and leans toward whoever is furthest behind. It shows a
numbered call sheet and copies the call-in line script.

- Screens: `ua-callin/` (copied in at build time).
- `.github/workflows/ua-callin-app.yml` tests the screens in Chrome at phone size (`test/web.mjs`), builds the APK and
  publishes it as the `ua-callin-latest` release:
  https://github.com/JWillHub/Claude-/releases/download/ua-callin-latest/ua-callin.apk
- Signed with the same private key as the other apps. Package: `io.github.jwillhub.uacallin`.
- The client list is saved on the phone only. Clients > Copy backup copies it as text.
