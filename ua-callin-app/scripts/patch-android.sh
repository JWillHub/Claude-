#!/usr/bin/env bash
# Adds UA Call-in's parts to the Android project Capacitor generates (run from ua-callin-app/ after `npx cap add android`).
set -euo pipefail
PKG=io/github/jwillhub/uacallin
SRC=android/app/src/main/java/$PKG
RES=android/app/src/main/res
mkdir -p "$SRC"
cp native/java/*.java "$SRC/"

# Sign every build with the same private key (unlocked in the workflow from signing.keystore.enc), so a new version
# installs over the old one and the saved client list is kept. Each build also gets a higher version number.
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

# Manifest: phone held upright
MANIFEST=android/app/src/main/AndroidManifest.xml
python3 - "$MANIFEST" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
assert '<application' in s and 'android:name=".MainActivity"' in s
if 'screenOrientation' not in s:
    s = s.replace('android:name=".MainActivity"', 'android:name=".MainActivity"\n            android:screenOrientation="portrait"', 1)
if 'windowSoftInputMode' not in s:
    s = s.replace('android:name=".MainActivity"', 'android:name=".MainActivity"\n            android:windowSoftInputMode="adjustResize"', 1)
open(p, 'w').write(s)
PY

# App icon: plain picture for old Android versions, then the adaptive one (blue background, list, themed-icon layer)
rm -rf "$RES"/mipmap-anydpi-v26
for d in "$RES"/mipmap-*; do rm -f "$d/ic_launcher_foreground.png"; done
cp -r native/res/* "$RES"/
grep -n 'screenOrientation\|windowSoftInputMode' "$MANIFEST"
echo "patched"
