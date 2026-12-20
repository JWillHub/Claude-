#!/usr/bin/env bash
# Adds the native player to the Android project Capacitor generates (run from lumen-app/ after `npx cap add android`).
set -euo pipefail
PKG=io/github/jwillhub/lumen
SRC=android/app/src/main/java/$PKG
mkdir -p "$SRC"
cp native/*.java "$SRC/"
mkdir -p android/app/src/main/res/xml
cp native/res/xml/update_paths.xml android/app/src/main/res/xml/
# Continue Watching home screen widget: its layout, pictures, size rules and description
cp native/res/xml/lumen_widget_info.xml android/app/src/main/res/xml/
mkdir -p android/app/src/main/res/layout android/app/src/main/res/values
cp native/res/layout/*.xml android/app/src/main/res/layout/
cp native/res/values/lumen_widget.xml android/app/src/main/res/values/

# Player libraries: Media3 ExoPlayer + UI, and Jellyfin's prebuilt FFmpeg audio decoder for DTS / TrueHD
cat >> android/app/build.gradle <<'GRADLE'

dependencies {
    implementation "androidx.media3:media3-exoplayer:1.9.0"
    implementation "androidx.media3:media3-exoplayer-hls:1.9.0"
    implementation "androidx.media3:media3-ui:1.9.0"
    implementation "org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1"
    // casting to Chromecast TVs (VIZIO has it built in)
    implementation "androidx.media3:media3-cast:1.9.0"
    implementation "androidx.mediarouter:mediarouter:1.7.0"
}
GRADLE

# Sign every build with the same private key (unlocked in the workflow from signing.keystore.enc), so a new version installs over the old one
cat >> android/app/build.gradle <<'GRADLE'

android {
    // each build gets its own version number, so Android treats every download as a real update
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
        // the app you install: a normal (release) build, so Android runs it at full speed. Same key, so it updates over the old one.
        release {
            signingConfig signingConfigs.debug
            debuggable false
            minifyEnabled false
        }
    }
    lint { checkReleaseBuilds false }
}
GRADLE

# Register the player screen
MANIFEST=android/app/src/main/AndroidManifest.xml
python3 - "$MANIFEST" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
act = ('        <activity android:name="io.github.jwillhub.lumen.PlayerActivity"\n'
       '            android:theme="@style/AppTheme.NoActionBar"\n'
       '            android:supportsPictureInPicture="true"\n'
       '            android:resizeableActivity="true"\n'
       '            android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode"\n'
       '            android:screenOrientation="sensorLandscape"\n'
       '            android:exported="false" />\n')
prov = ('        <provider android:name="io.github.jwillhub.lumen.UpdateFileProvider"\n'
        '            android:authorities="io.github.jwillhub.lumen.updates"\n'
        '            android:exported="false" android:grantUriPermissions="true">\n'
        '            <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/update_paths" />\n'
        '        </provider>\n')
assert '</application>' in s and '<application' in s
cast = ('        <meta-data android:name="com.google.android.gms.cast.framework.OPTIONS_PROVIDER_CLASS_NAME"\n'
        '            android:value="io.github.jwillhub.lumen.CastOptionsProvider" />\n')
widget = ('        <receiver android:name="io.github.jwillhub.lumen.LumenWidget" android:label="Continue Watching"\n'
          '            android:exported="true">\n'
          '            <intent-filter><action android:name="android.appwidget.action.APPWIDGET_UPDATE" /></intent-filter>\n'
          '            <meta-data android:name="android.appwidget.provider" android:resource="@xml/lumen_widget_info" />\n'
          '        </receiver>\n')
s = s.replace('</application>', act + prov + cast + widget + '    </application>', 1)
s = s.replace('<application', '<application android:largeHeap="true"', 1) if 'largeHeap' not in s else s
# plain-http calls to the Roku on the home network (Settings, Roku)
s = s.replace('<application', '<application android:usesCleartextTraffic="true"', 1) if 'usesCleartextTraffic' not in s else s
s = s.replace('<application', '<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />\n    <uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />\n    <uses-permission android:name="android.permission.VIBRATE" />\n    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />\n    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />\n    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />\n    <uses-permission android:name="android.permission.RECORD_AUDIO" />\n    <application', 1)
# voice search: let the app see the phone's speech recognition service (Android 11+ hides other apps' services otherwise)
if '<queries>' not in s:
    s = s.replace('<application', '<queries><intent><action android:name="android.speech.RecognitionService" /></intent></queries>\n    <application', 1)
open(p, 'w').write(s)
PY

# App icon: plain picture for old Android versions (the generated adaptive icon is replaced below)
RES=android/app/src/main/res
rm -rf "$RES"/mipmap-anydpi-v26
for d in "$RES"/mipmap-*; do
  cp www/icon-192.png "$d/ic_launcher.png"
  cp www/icon-192.png "$d/ic_launcher_round.png"
  rm -f "$d/ic_launcher_foreground.png"
done
# Adaptive icon (Android 8+): glass background + logo, plus a one-color layer so "Themed icons" (Android 13+) can tint it
cp -r native/res/mipmap-* "$RES"/
# plain play/pause icons for the player (replace media3's filled-circle ones)
mkdir -p "$RES"/drawable && cp native/res/drawable/*.xml "$RES"/drawable/
echo "patched"
