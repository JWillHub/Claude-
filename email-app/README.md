# Glass Mail (email app)
Josh's own email app for his Galaxy S26 Ultra, in the black liquid glass look from the mockup: pure black, frosted glass
panels, Manrope, a blue-violet glow on what's selected. "Glass Mail" is a placeholder name.

- Gmail and Outlook are two separate profiles, switched with the two long buttons at the top (no greeting header). Each shows
  its own inbox with its unread count. The screen stays put and only the mail list scrolls.
- Inbox, Sent and Trash (menu next to search), server-side search, pull down to check for new mail, load more at the bottom.
- Read: HTML mail in a dark web view (no scripts), inline pictures, attachments save to Downloads. Reply, Reply all, Forward
  (keeps attachments), Move to Trash, Mark unread.
- Write: To, Cc, Bcc, Subject, attach files. Nothing goes out until Send is tapped.
- New mail notes about every 15 minutes (Settings can turn them off).

Sign-in
- Gmail: IMAP + SMTP with a Google app password (needs 2-Step Verification). Google's own password never goes in the app.
- Outlook (work, Microsoft 365): Microsoft's device-code sign-in with IMAP/SMTP over OAuth (XOAUTH2). It needs an app
  registration in the organization's Microsoft Entra (public client flows on, delegated IMAP.AccessAsUser.All + SMTP.Send)
  and IMAP + SMTP AUTH on for the mailbox. The app ID is pasted into the app once.
- Secrets (app password, Microsoft refresh token) are encrypted with a key kept in the phone's Android Keystore.

Build: `.github/workflows/email-app.yml` builds, runs `test/run.py` on an emulator against a local GreenMail server
(`test/seed.py` adds sample mail), and publishes `email.apk` to the `email-latest` release on pushes to main.
Signed with the same private key as the other apps. Package: `io.github.jwillhub.mail`.
Libraries: Jakarta Mail for Android (`com.sun.mail:android-mail`, EPL 2.0). Font: Manrope (SIL OFL, see assets).
