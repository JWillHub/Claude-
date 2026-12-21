#!/usr/bin/env bash
# Adds Car mode's parts to the Android project Capacitor generates (run from car-mode-app/ after `npx cap add android`).
set -euo pipefail
PKG=io/github/jwillhub/carmode
SRC=android/app/src/main/java/$PKG
RES=android/app/src/main/res
mkdir -p "$SRC" "$RES"/drawable
cp native/*.java "$SRC/"
cp native/res/drawable/*.xml "$RES"/drawable/

# Sign every build with the same private key (unlocked in the workflow from signing.keystore.enc), so a new version installs over the old one
cat >> android/app/build.gradle <<'GRADLE'

android {
    defaultConfig {
        versionCode((System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInteger())
        versionName("1." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0"))
    }
    signingConfigs {
        debug {
            storeFile file("../../debug.keystore")
            storePassword(System.getenv("KS_PASS") ?: "android")
            keyAlias "androiddebugkey"
            keyPassword(System.getenv("KS_PASS") ?: "android")
        }
    }
    buildTypes {
        debug { signingConfig signingConfigs.debug }
        release {
            signingConfig signingConfigs.debug
            debuggable false
            minifyEnabled false
        }
    }
    lint { checkReleaseBuilds false }
}
GRADLE

MANIFEST=android/app/src/main/AndroidManifest.xml
python3 - "$MANIFEST" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
assert '</application>' in s and '<application' in s
parts = (
    # sees new texts and the music that's playing (once "notification access" is allowed)
    '        <service android:name="io.github.jwillhub.carmode.TextListener"\n'
    '            android:label="Car mode: read texts and music"\n'
    '            android:exported="true"\n'
    '            android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">\n'
    '            <intent-filter><action android:name="android.service.notification.NotificationListenerService" /></intent-filter>\n'
    '        </service>\n'
    # opens Car mode when the car's Bluetooth connects
    '        <receiver android:name="io.github.jwillhub.carmode.CarConnectReceiver" android:exported="true">\n'
    '            <intent-filter><action android:name="android.bluetooth.device.action.ACL_CONNECTED" /></intent-filter>\n'
    '        </receiver>\n'
)
s = s.replace('</application>', parts + '    </application>', 1)
# landscape, for a phone in a dash mount (either way up); one Car mode screen only
s = s.replace('android:name=".MainActivity"', 'android:name=".MainActivity"\n            android:screenOrientation="sensorLandscape"\n            android:showWhenLocked="true"', 1)
s = s.replace('android:launchMode="singleTask"', 'android:launchMode="singleTask"', 1)
perms = [
    'android.permission.INTERNET',
    'android.permission.RECORD_AUDIO',
    'android.permission.READ_CONTACTS',
    'android.permission.CALL_PHONE',
    'android.permission.BLUETOOTH_CONNECT',
    'android.permission.POST_NOTIFICATIONS',
    'android.permission.SYSTEM_ALERT_WINDOW',
    'android.permission.USE_FULL_SCREEN_INTENT',
    'android.permission.MODIFY_AUDIO_SETTINGS',
]
head = ''.join(f'<uses-permission android:name="{x}" />\n    ' for x in perms if x not in s)
head += '<uses-permission android:name="android.permission.BLUETOOTH" android:maxSdkVersion="30" />\n    '
head += '<uses-feature android:name="android.hardware.bluetooth" android:required="false" />\n    '
head += '<uses-feature android:name="android.hardware.telephony" android:required="false" />\n    '
# apps Car mode needs to see: the Claude app, the phone's speech recognizer and its text-to-speech voice
head += ('<queries>\n'
         '        <package android:name="com.anthropic.claude" />\n'
         '        <intent><action android:name="android.speech.RecognitionService" /></intent>\n'
         '        <intent><action android:name="android.intent.action.TTS_SERVICE" /></intent>\n'
         '    </queries>\n    ')
s = s.replace('<application', head + '<application', 1)
open(p, 'w').write(s)
PY
grep -q 'launchMode' "$MANIFEST" && echo "launchMode present" || true

# App icon: the same picture for every size
rm -rf "$RES"/mipmap-anydpi-v26
for d in "$RES"/mipmap-*; do
  cp www/icon-192.png "$d/ic_launcher.png"
  cp www/icon-192.png "$d/ic_launcher_round.png"
  rm -f "$d/ic_launcher_foreground.png"
done
echo "patched"
