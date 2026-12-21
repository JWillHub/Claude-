# Talk Button
A big Home screen button that opens Claude and starts a live voice chat. Native Android, no web page, no internet permission.

- The widget opens `https://claude.ai/new` in the Claude app; `PressService` (accessibility) then presses the voice button.
- If a Claude update renames that button, add its new label to `LABELS` in `PressService.java`.
- `stub/` stands in for Claude on the test emulator and is never published. GitHub tests each build before it is released.
