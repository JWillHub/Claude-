# UA Desk for Android

A helper for a UA testing site: random call-in draws with a saved record of each one, a daily testing log, and
Kansas and Missouri client tracking. Its screens are `ua-testing/` (copied in at build time), so the app and the web
version always match. Everything is kept on the phone in the app's own storage; the page's security policy blocks every
network connection, and Android's automatic cloud backup is turned off for this app. Data moves between devices only
through the app's own backup file (optionally locked with a password).

- `.github/workflows/ua-testing-app.yml` builds the APK and publishes it as the `ua-desk-latest` release:
  https://github.com/JWillHub/Claude-/releases/download/ua-desk-latest/ua-desk.apk
- Web version: https://jwillhub.github.io/Claude-/ua-testing/
- Signed with the same private key as Lumen, Dawn and Ledger. Package: `io.github.jwillhub.uadesk`.
- "UA Desk" is a working name. No agency name is built in; the site name is a setting.
