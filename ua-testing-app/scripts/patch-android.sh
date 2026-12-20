#!/usr/bin/env bash
# Adds UA Desk's parts to the Android project Capacitor generates (run from ua-testing-app/ after `npx cap add android`).
set -euo pipefail
PKG=io/github/jwillhub/uadesk
SRC=android/app/src/main/java/$PKG
RES=android/app/src/main/res
mkdir -p "$SRC"
cp native/*.java "$SRC/"

# Sign every build with the same private key (unlocked in the workflow from signing.keystore.enc), so a new version
# installs over the old one and the app's data is kept. Each build also gets a higher version number.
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

# Manifest: keep client information out of Android's automatic cloud backup (the app's own backup file is the way to move it)
MANIFEST=android/app/src/main/AndroidManifest.xml
python3 - "$MANIFEST" <<'PY'
import re, sys
p = sys.argv[1]; s = open(p).read()
assert '<application' in s and 'android:name=".MainActivity"' in s
s = re.sub(r'android:allowBackup="[^"]*"', 'android:allowBackup="false"', s)
if 'allowBackup' not in s:
    s = s.replace('<application', '<application android:allowBackup="false"', 1)
if 'fullBackupContent' not in s:
    s = s.replace('<application', '<application android:fullBackupContent="false"', 1)
open(p, 'w').write(s)
PY

# App icon: plain picture for old Android versions, then the adaptive one (dark background, cup mark, themed-icon layer)
rm -rf "$RES"/mipmap-anydpi-v26
for d in "$RES"/mipmap-*; do
  cp www/icon-192.png "$d/ic_launcher.png"
  cp www/icon-192.png "$d/ic_launcher_round.png"
  rm -f "$d/ic_launcher_foreground.png"
done
cp -r native/res/mipmap-* "$RES"/
grep -n 'allowBackup' "$MANIFEST"
echo "patched"
