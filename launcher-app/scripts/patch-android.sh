#!/usr/bin/env bash
# Adds Tiles' parts to the Android project Capacitor generates (run from launcher-app/ after `npx cap add android`).
set -euo pipefail
PKG=io/github/jwillhub/tiles
SRC=android/app/src/main/java/$PKG
RES=android/app/src/main/res
mkdir -p "$SRC" "$RES"/anim "$RES"/xml "$RES"/values
cp native/*.java "$SRC/"
cp native/res/anim/*.xml "$RES"/anim/
cp native/res/xml/*.xml "$RES"/xml/
cp native/res/values/tiles_strings.xml "$RES"/values/
# Home shows the phone's wallpaper: our theme replaces Capacitor's splash theme
cp native/res/values/styles.xml "$RES"/values/styles.xml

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
import sys, re
p = sys.argv[1]; s = open(p).read()
assert '</application>' in s and '<application' in s and 'android:name=".MainActivity"' in s
P = 'io.github.jwillhub.tiles'
parts = (
    # the Today panel (widgets)
    f'        <activity android:name="{P}.TodayActivity" android:exported="false" android:theme="@style/TodayTheme"\n'
    '            android:excludeFromRecents="true" android:screenOrientation="userPortrait"\n'
    '            android:configChanges="orientation|keyboardHidden|keyboard|screenSize|smallestScreenSize|screenLayout|uiMode|density" />\n'
    # dots on tiles (once notification access is allowed)
    f'        <service android:name="{P}.BadgeListener" android:label="Tiles notification dots" android:exported="true"\n'
    '            android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">\n'
    '            <intent-filter><action android:name="android.service.notification.NotificationListenerService" /></intent-filter>\n'
    '        </service>\n'
    # double-tap to lock (once its accessibility switch is on)
    f'        <service android:name="{P}.LockService" android:label="Tiles double-tap to lock" android:exported="true"\n'
    '            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">\n'
    '            <intent-filter><action android:name="android.accessibilityservice.AccessibilityService" /></intent-filter>\n'
    '            <meta-data android:name="android.accessibilityservice" android:resource="@xml/tiles_lock_service" />\n'
    '        </service>\n'
    f'        <receiver android:name="{P}.ShuffleReceiver" android:exported="false" />\n'
    f'        <provider android:name="{P}.FilesProvider" android:authorities="{P}.files"\n'
    '            android:exported="false" android:grantUriPermissions="true">\n'
    '            <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/tiles_paths" />\n'
    '        </provider>\n'
)
s = s.replace('</application>', parts + '    </application>', 1)

# MainActivity becomes a home app: it answers the Home button
i = s.index('android:name=".MainActivity"')
j = s.index('</intent-filter>', i) + len('</intent-filter>')
home = ('\n            <intent-filter>\n'
        '                <action android:name="android.intent.action.MAIN" />\n'
        '                <category android:name="android.intent.category.HOME" />\n'
        '                <category android:name="android.intent.category.DEFAULT" />\n'
        '            </intent-filter>')
s = s[:j] + home + s[j:]
s = s.replace('android:name=".MainActivity"',
              'android:name=".MainActivity"\n'
              '            android:clearTaskOnLaunch="true"\n'
              '            android:resumeWhilePausing="true"\n'
              '            android:excludeFromRecents="true"\n'
              '            android:windowSoftInputMode="adjustNothing"', 1)
s = re.sub(r'android:launchMode="[^"]*"', 'android:launchMode="singleTask"', s, count=1)
if 'android:launchMode=' not in s:
    s = s.replace('android:name=".MainActivity"', 'android:name=".MainActivity"\n            android:launchMode="singleTask"', 1)

perms = [
    'android.permission.INTERNET',
    'android.permission.QUERY_ALL_PACKAGES',
    'android.permission.SET_WALLPAPER',
    'android.permission.EXPAND_STATUS_BAR',
    'android.permission.REQUEST_DELETE_PACKAGES',
    'android.permission.REQUEST_INSTALL_PACKAGES',
    'android.permission.USE_BIOMETRIC',
    'android.permission.ACCESS_WIFI_STATE',
    'android.permission.VIBRATE',
]
head = ''.join(f'<uses-permission android:name="{x}" />\n    ' for x in perms if f'"{x}"' not in s)
head += '<uses-permission android:name="android.permission.BLUETOOTH" android:maxSdkVersion="30" />\n    '
s = s.replace('<application', head + '<application', 1)
open(p, 'w').write(s)
print(s)
PY

# App icon: the same picture for every size
rm -rf "$RES"/mipmap-anydpi-v26
for d in "$RES"/mipmap-*; do
  cp www/icon-192.png "$d/ic_launcher.png"
  cp www/icon-192.png "$d/ic_launcher_round.png"
  rm -f "$d/ic_launcher_foreground.png"
done
echo "patched"
