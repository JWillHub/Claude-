#!/usr/bin/env bash
# Adds Darts' parts to the Android project Capacitor generates (run from darts-app/ after `npx cap add android`).
set -euo pipefail
PKG=io/github/jwillhub/darts
SRC=android/app/src/main/java/$PKG
RES=android/app/src/main/res
mkdir -p "$SRC"
cp native/java/*.java "$SRC/"

# Sign every build with the same private key (unlocked in the workflow from signing.keystore.enc), so a new version
# installs over the old one and the saved game is kept. Each build also gets a higher version number.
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

# Manifest: phone held upright, buzz on each dart, microphone for voice entry
MANIFEST=android/app/src/main/AndroidManifest.xml
python3 - "$MANIFEST" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
assert '<application' in s and 'android:name=".MainActivity"' in s
if 'android.permission.VIBRATE' not in s:
    s = s.replace('<application', '<uses-permission android:name="android.permission.VIBRATE" />\n    <application', 1)
if 'android.permission.RECORD_AUDIO' not in s:   # voice entry: the phone asks once before the mic is used
    s = s.replace('<application', '<uses-permission android:name="android.permission.RECORD_AUDIO" />\n    <queries><intent><action android:name="android.speech.RecognitionService" /></intent></queries>\n    <application', 1)
if 'screenOrientation' not in s:
    s = s.replace('android:name=".MainActivity"', 'android:name=".MainActivity"\n            android:screenOrientation="portrait"', 1)
open(p, 'w').write(s)
PY

# App icon: plain picture for old Android versions, then the adaptive one (black background, board, themed-icon layer)
rm -rf "$RES"/mipmap-anydpi-v26
for d in "$RES"/mipmap-*; do rm -f "$d/ic_launcher_foreground.png"; done
cp -r native/res/* "$RES"/
# Window behind the app: black from the first frame (no white splash, no gray strips around the bars), light bar icons
STYLES=android/app/src/main/res/values/styles.xml
python3 - "$STYLES" <<'PY'
import re, sys
p = sys.argv[1]; s = open(p).read()
items = ('<item name="android:windowBackground">@android:color/black</item>'
         '<item name="android:statusBarColor">@android:color/black</item>'
         '<item name="android:navigationBarColor">@android:color/black</item>'
         '<item name="android:windowLightStatusBar">false</item>'
         '<item name="android:windowLightNavigationBar">false</item>')
s = re.sub(r'(<style name="AppTheme[^"]*"[^>]*>)', lambda m: m.group(1) + items, s)
s = s.replace('<item name="android:background">@drawable/splash</item>', '')
open(p, 'w').write(s)
print(s)
PY
grep -n 'VIBRATE\|RECORD_AUDIO\|RecognitionService\|screenOrientation' "$MANIFEST"
echo "patched"
