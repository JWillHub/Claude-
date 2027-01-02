# Glass and Shade (privacy browsers)

Two looks of one small Android browser, built from the same code as two apps:

- **Glass** (look 1): drifting glows, a glass search pill, and a ring you hold to close every tab and clear history, cookies and site data.
- **Shade** (look 5): the address bar in the middle with tab cards under it, and a shade pulled down from the top that wipes what is ticked.

Both block requests to common ad and tracking hosts, refuse third-party cookies, keep no history after the app closes, and search with DuckDuckGo.

The workflow `.github/workflows/browser-app.yml` builds both, opens real pages and wipes on an emulator, then publishes
`glass.apk` to the `glass-browser-latest` release and `shade.apk` to `shade-browser-latest`.
