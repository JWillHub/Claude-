# Gallery for Android

Josh's own photo and video gallery, in the look from the gallery mockup: near-black ground, dark cards,
one coral accent, Schibsted Grotesk, and a floating pill bar (Photos, Albums, Search, Shared).

This one is a native Android app (Kotlin + Jetpack Compose), not a web page in a wrapper, so the grid stays
smooth with thousands of photos. It reads the phone's own photo library (Android's MediaStore) and keeps
nothing online.

- Photos: grid by day, filter chips (All, Videos, Favorites, Screenshots), video length on each video, hold to select many.
- Albums: the phone's real folders, plus Hidden (fingerprint), Recycle bin, Duplicates and Large videos.
- Viewer: swipe between items, pinch or double-tap to zoom, videos play, date/place/size line, details sheet.
- Edit: Adjust (light, contrast, color), 8 filters, crop with fixed shapes, turn left/right. Saves a new copy in
  Pictures/Gallery edits; the original is never changed.
- Delete uses Android's own trash, so Android asks first and keeps things 30 days; the Recycle bin shows them with restore.
- Favorites, Hidden and share history are kept in the app only. Hidden hides from this app, not from Samsung's Gallery.

Build: `.github/workflows/gallery-app.yml` builds and publishes the `gallery-latest` release:
https://github.com/JWillHub/Claude-/releases/download/gallery-latest/gallery.apk

Signed with the same private key as Beam, Dawn and Car mode. Package: `io.github.jwillhub.gallery`.
Font: Schibsted Grotesk (SIL Open Font License, FONT-LICENSE-OFL.txt).
