#!/usr/bin/env bash
# Adds Beam's parts to the Android project Capacitor generates (run from beam-app/ after `npx cap add android`).
set -euo pipefail
PKG=io/github/jwillhub/beam
SRC=android/app/src/main/java/$PKG
RES=android/app/src/main/res
mkdir -p "$SRC" "$RES"/xml "$RES"/layout "$RES"/drawable "$RES"/values
cp native/*.java "$SRC/"
cp native/res/xml/*.xml "$RES"/xml/
# the home screen widgets: their layouts, glass shapes and power button
cp native/res/layout/*.xml "$RES"/layout/
cp native/res/drawable/*.xml "$RES"/drawable/
cp native/res/values/*.xml "$RES"/values/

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
    '        <provider android:name="io.github.jwillhub.beam.UpdateFileProvider"\n'
    '            android:authorities="io.github.jwillhub.beam.updates"\n'
    '            android:exported="false" android:grantUriPermissions="true">\n'
    '            <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/update_paths" />\n'
    '        </provider>\n'
)
# four home screen widgets, and the screen that asks which TV a widget is for
for cls, label, info in [('BeamWidget', 'Beam rail', 'beam_widget_info'), ('BeamRailSmall', 'Beam rail, small', 'beam_w_rail_small_info'),
                         ('BeamAppsSquare', 'Beam apps', 'beam_w_apps_square_info'), ('BeamAppsWide', 'Beam apps, wide', 'beam_w_apps_wide_info')]:
    parts += (
        f'        <receiver android:name="io.github.jwillhub.beam.{cls}" android:exported="true" android:label="{label}">\n'
        '            <intent-filter><action android:name="android.appwidget.action.APPWIDGET_UPDATE" /></intent-filter>\n'
        f'            <meta-data android:name="android.appwidget.provider" android:resource="@xml/{info}" />\n'
        '        </receiver>\n'
    )
parts += (
    '        <activity android:name="io.github.jwillhub.beam.BeamWidgetSetup" android:exported="true" android:excludeFromRecents="true"\n'
    '            android:taskAffinity="" android:theme="@android:style/Theme.DeviceDefault.Dialog.NoActionBar">\n'
    '            <intent-filter><action android:name="android.appwidget.action.APPWIDGET_CONFIGURE" /></intent-filter>\n'
    '        </activity>\n'
)
s = s.replace('</application>', parts + '    </application>', 1)
# the Roku answers on plain http on the home network
if 'usesCleartextTraffic' not in s:
    s = s.replace('<application', '<application android:usesCleartextTraffic="true"', 1)
# portrait only: a remote held in one hand
s = s.replace('android:name=".MainActivity"', 'android:name=".MainActivity"\n            android:screenOrientation="portrait"', 1)
perms = [
    'android.permission.INTERNET',
    'android.permission.ACCESS_NETWORK_STATE',
    'android.permission.ACCESS_WIFI_STATE',
    'android.permission.CHANGE_WIFI_MULTICAST_STATE',
    'android.permission.VIBRATE',
    'android.permission.REQUEST_INSTALL_PACKAGES',
]
head = ''.join(f'<uses-permission android:name="{x}" />\n    ' for x in perms if x not in s)
# lets Beam open Lumen on the phone, borrow the logos of the streaming apps installed on it, and open Android's speech box
pk = ['io.github.jwillhub.lumen', 'com.netflix.mediaclient', 'com.google.android.youtube', 'com.amazon.avod.thirdpartyclient',
      'com.disney.disneyplus', 'com.hulu.plus', 'com.wbd.stream', 'com.hbo.hbonow', 'com.peacocktv.peacockandroid', 'com.cbs.app',
      'com.plexapp.android', 'com.tubitv', 'com.google.android.apps.youtube.unplugged', 'com.apple.atve.android.appletv']
head += '<queries>' + ''.join(f'<package android:name="{x}" />' for x in pk)
head += '<intent><action android:name="android.speech.action.RECOGNIZE_SPEECH" /></intent></queries>\n    '
s = s.replace('<application', head + '<application', 1)
open(p, 'w').write(s)
PY

# App icon: plain picture for old Android versions, then the adaptive one (glass background, remote mark, themed-icon layer)
rm -rf "$RES"/mipmap-anydpi-v26
for d in "$RES"/mipmap-*; do
  cp www/icon-192.png "$d/ic_launcher.png"
  cp www/icon-192.png "$d/ic_launcher_round.png"
  rm -f "$d/ic_launcher_foreground.png"
done
cp -r native/res/mipmap-* "$RES"/
echo "patched"
