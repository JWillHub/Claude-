# Leavenworth Help Map

Live: https://jwillhub.github.io/Claude-/resource-map/

All places live in `listings.json`. Each one has a `checked` date (shown as "Last checked") and `confirmed` (true only when the address and hours came from the place's own or an official page). Listings older than 90 days show "May be out of date".

To update: edit the listing in `listings.json`, set `checked` to today, and set the top-level `updated` date. Map pins (`coords.json`) are filled in automatically by the "Resource map coordinates" workflow whenever `listings.json` changes.
