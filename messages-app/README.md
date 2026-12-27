# Comic (messages app)
Josh's own texting app for his Galaxy S26 Ultra, in the "Comic" look: messages in inked speech balloons inside a comic panel, Comic Neue lettering (bold italic titles, normal case). Every color can be changed in Settings (presets plus a color picker), saved on the phone. "Comic" is a placeholder name.

- It's a full default texting app: plain texts (SMS), picture and group texts (MMS), notifications with Reply and Mark as read, "reply with a text" when declining calls, blocking. Chat features (RCS) stay with Google Messages.
- Native Android, no internet permission: the phone's own MMS service does the network part.
- MMS reading and writing uses the AOSP PDU classes from `com.klinkerapps:android-smsmms` (Apache 2.0); its sending and receiving code isn't used.
- GitHub builds, tests on an emulator (texts arrive from the emulator's pretend cell network) and publishes `messages.apk` to the `messages-latest` release on every push to main.
- Font: Comic Neue (SIL Open Font License, see `app/src/main/assets/comicneue-OFL.txt`).
