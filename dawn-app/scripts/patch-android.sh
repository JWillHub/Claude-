#!/usr/bin/env bash
# Adds Dawn's alarm parts to the Android project Capacitor generates (run from dawn-app/ after `npx cap add android`).
set -euo pipefail
PKG=io/github/jwillhub/dawn
SRC=android/app/src/main/java/$PKG
RES=android/app/src/main/res
mkdir -p "$SRC" "$RES"/xml "$RES"/layout "$RES"/values "$RES"/drawable "$RES"/raw
cp native/*.java "$SRC/"
cp native/res/xml/*.xml "$RES"/xml/
cp native/res/layout/*.xml "$RES"/layout/
cp native/res/values/*.xml "$RES"/values/
cp native/res/drawable/*.xml "$RES"/drawable/
# alarm sounds (the same files the web preview plays)
for f in www/sounds/*.wav; do cp "$f" "$RES/raw/dawn_$(basename "$f")"; done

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
P = 'io.github.jwillhub.dawn.'
parts = (
    # the alarm screen: over the lock screen, its own task so it never brings up the app behind it
    f'        <activity android:name="{P}RingActivity"\n'
    '            android:theme="@android:style/Theme.Material.NoActionBar"\n'
    '            android:showWhenLocked="true" android:turnScreenOn="true"\n'
    '            android:excludeFromRecents="true" android:taskAffinity="io.github.jwillhub.dawn.ring"\n'
    '            android:launchMode="singleInstance" android:screenOrientation="portrait"\n'
    '            android:exported="false" />\n'
    f'        <service android:name="{P}RingService" android:exported="false"\n'
    '            android:foregroundServiceType="mediaPlayback" />\n'
    f'        <service android:name="{P}NoiseService" android:exported="false"\n'
    '            android:foregroundServiceType="mediaPlayback" />\n'
    f'        <service android:name="{P}CalmTile" android:exported="true" android:label="Calming sounds"\n'
    '            android:icon="@drawable/dawn_note" android:permission="android.permission.BIND_QUICK_SETTINGS_TILE">\n'
    '            <intent-filter><action android:name="android.service.quicksettings.action.QS_TILE" /></intent-filter>\n'
    '        </service>\n'
    f'        <receiver android:name="{P}AlarmReceiver" android:exported="true">\n'
    '            <intent-filter>\n'
    '                <action android:name="android.intent.action.BOOT_COMPLETED" />\n'
    '                <action android:name="android.intent.action.TIME_SET" />\n'
    '                <action android:name="android.intent.action.TIMEZONE_CHANGED" />\n'
    '                <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />\n'
    '                <action android:name="android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" />\n'
    '            </intent-filter>\n'
    '        </receiver>\n'
    f'        <receiver android:name="{P}DawnWidget" android:label="Next alarm" android:exported="true">\n'
    '            <intent-filter><action android:name="android.appwidget.action.APPWIDGET_UPDATE" /></intent-filter>\n'
    '            <meta-data android:name="android.appwidget.provider" android:resource="@xml/dawn_widget_info" />\n'
    '        </receiver>\n'
    f'        <provider android:name="{P}UpdateFileProvider"\n'
    '            android:authorities="io.github.jwillhub.dawn.updates"\n'
    '            android:exported="false" android:grantUriPermissions="true">\n'
    '            <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/update_paths" />\n'
    '        </provider>\n'
)
s = s.replace('</application>', parts + '    </application>', 1)
perms = [
    'android.permission.SCHEDULE_EXACT_ALARM" android:maxSdkVersion="32',
    'android.permission.USE_EXACT_ALARM',
    'android.permission.USE_FULL_SCREEN_INTENT',
    'android.permission.POST_NOTIFICATIONS',
    'android.permission.RECEIVE_BOOT_COMPLETED',
    'android.permission.WAKE_LOCK',
    'android.permission.VIBRATE',
    'android.permission.FOREGROUND_SERVICE',
    'android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK',
    'android.permission.MODIFY_AUDIO_SETTINGS',
    'android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS',
    'android.permission.REQUEST_INSTALL_PACKAGES',
    'android.permission.ACCESS_NOTIFICATION_POLICY',
]
s = s.replace('<application', ''.join(f'<uses-permission android:name="{x}" />\n    ' for x in perms) + '<application', 1)
open(p, 'w').write(s)
PY

# App icon: plain picture for old Android versions, then the adaptive one (glass background, sunrise mark, themed-icon layer)
rm -rf "$RES"/mipmap-anydpi-v26
for d in "$RES"/mipmap-*; do
  cp www/icon-192.png "$d/ic_launcher.png"
  cp www/icon-192.png "$d/ic_launcher_round.png"
  rm -f "$d/ic_launcher_foreground.png"
done
cp -r native/res/mipmap-* "$RES"/
echo "patched"
