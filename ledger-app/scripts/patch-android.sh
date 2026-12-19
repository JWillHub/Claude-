#!/usr/bin/env bash
# Adds Ledger's parts to the Android project Capacitor generates (run from ledger-app/ after `npx cap add android`).
set -euo pipefail
PKG=io/github/jwillhub/ledger
SRC=android/app/src/main/java/$PKG
RES=android/app/src/main/res
mkdir -p "$SRC"
cp native/*.java "$SRC/"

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
assert 'android:name=".MainActivity"' in s
# portrait only, like a paper day planner
s = s.replace('android:name=".MainActivity"', 'android:name=".MainActivity"\n            android:screenOrientation="portrait"', 1)
if 'android.permission.VIBRATE' not in s:
    s = s.replace('<application', '<uses-permission android:name="android.permission.VIBRATE" />\n    <application', 1)
# the phone's calendar, which the Outlook app keeps in step with Outlook
for perm in ('READ_CALENDAR', 'WRITE_CALENDAR'):
    if 'android.permission.' + perm not in s:
        s = s.replace('<application', '<uses-permission android:name="android.permission.' + perm + '" />\n    <application', 1)
open(p, 'w').write(s)
PY

# App icon: plain picture for old Android versions, then the adaptive one (dark background, day mark, themed-icon layer)
rm -rf "$RES"/mipmap-anydpi-v26
for d in "$RES"/mipmap-*; do
  cp www/icon-192.png "$d/ic_launcher.png"
  cp www/icon-192.png "$d/ic_launcher_round.png"
  rm -f "$d/ic_launcher_foreground.png"
done
cp -r native/res/mipmap-* "$RES"/
echo "patched"
