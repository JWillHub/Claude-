# Beam for Android

A Wi-Fi remote for the two TVs at home: a Roku TV and a VIZIO SmartCast TV. Its screens are `beam/` (copied in at
build time); the parts that talk to the TVs live natively in `native/TvNetPlugin.java`.

- Roku: Roku's External Control Protocol, plain HTTP on port 8060 (keys, typing, channel list and launch).
- VIZIO: the SmartCast API, HTTPS on port 7345 (or 9000) with the TV's self-signed certificate, which is accepted
  only for home-network addresses. First use pairs with a PIN the TV shows; the token is kept on the phone.
- Lumen: on the VIZIO it opens Lumen's Cast receiver (app ID D7E9FAAB) through Chromecast built-in on port 8009.
  On the Roku it opens a sideloaded Lumen channel (`dev`) if one is installed.
- Finding TVs: SSDP, mDNS (`_viziocast._tcp`) and a quick sweep of the home network for ports 8060 and 7345.
- Home screen widget: `native/BeamWidget.java` with its layout and drawables in `native/res/`. The app copies the
  saved TVs to it (`TvNet.syncWidget`); it sends power, volume and mute straight to the TV. Tapping the TV's name
  switches TVs. Settings has an Add the widget button (`TvNet.pinWidget`).
- `.github/workflows/beam-app.yml` builds the APK and publishes it as the `beam-latest` release:
  https://github.com/JWillHub/Claude-/releases/download/beam-latest/beam.apk
- Signed with the same private key as Lumen and Dawn. Package: `io.github.jwillhub.beam`.
