# Lumen for Roku

A Roku version of Lumen in the Spotlight look: a wide picture of the title you are on across the top, your Real-Debrid library as rows of posters (Continue watching, Movies, TV shows),
a title page with copies or episodes, and Roku's own player with resume points. Files the TV can't play itself
(HEVC, 10-bit, 4K on a non-4K TV, DTS, TrueHD, AV1) go to Real-Debrid's converted stream.

- Sign-in happens on the TV: it shows a code to enter at real-debrid.com/device, and Real-Debrid gives the TV its own login.
  No keys are sent from the phone or over the home network.
- Posters come from TMDB. The key is optional and typed once with the remote (* > Add a TMDB key).
- Remote: * on the home screen opens search and settings; * while a video plays picks audio and subtitle tracks
  that are inside the file. Back goes back.
- Resume points are kept on the TV (they don't sync with the phone).

Files: `source/main.brs` starts the app, `components/MainScene` is the screens and remote,
`components/ApiTask` does the Real-Debrid and TMDB calls off the UI thread.

`.github/workflows/roku-lumen.yml` checks it with the BrightScript compiler and zips it as the `roku-latest` release:
https://github.com/JWillHub/Claude-/releases/download/roku-latest/lumen-roku.zip

Installed through the Roku's developer mode (sideloaded), so updates are uploaded the same way.
