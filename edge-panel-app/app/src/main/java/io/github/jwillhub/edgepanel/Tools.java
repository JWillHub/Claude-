package io.github.jwillhub.edgepanel;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.widget.Toast;

/** What each quick tool does. */
final class Tools {
    static boolean torchOn;
    private static String torchId;
    private static boolean watching;

    static void watchTorch(Context c) {
        if (watching) return;
        CameraManager cm = c.getSystemService(CameraManager.class);
        try {
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                Boolean flash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer face = ch.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash) && (torchId == null || (face != null && face == CameraCharacteristics.LENS_FACING_BACK))) torchId = id;
            }
            cm.registerTorchCallback(new CameraManager.TorchCallback() {
                @Override public void onTorchModeChanged(String id, boolean on) { if (id.equals(torchId)) torchOn = on; }
            }, new Handler(Looper.getMainLooper()));
            watching = true;
        } catch (Exception ignored) { }
    }

    /** @return true if the panel should stay open (a toggle), false if it should close */
    static boolean run(Context c, String tool, Runnable closePanel) {
        switch (tool) {
            case "flash":
                try {
                    if (torchId == null) { toast(c, "This phone has no flashlight."); return true; }
                    c.getSystemService(CameraManager.class).setTorchMode(torchId, !torchOn);
                    torchOn = !torchOn;
                } catch (Exception e) { toast(c, "The camera is busy, so the flashlight can’t turn on."); }
                return true;
            case "timer":
                closePanel.run();
                if (!go(c, new Intent(AlarmClock.ACTION_SHOW_TIMERS))) go(c, new Intent(AlarmClock.ACTION_SET_TIMER));
                return false;
            case "shot":
                closePanel.run();
                if (ShotService.self == null) {
                    go(c, new Intent(c, MainActivity.class).putExtra("show", "shot"));
                    toast(c, "Turn on the screenshot button first. The steps are on this page.");
                } else new Handler(Looper.getMainLooper()).postDelayed(ShotService::take, 450);
                return false;
            case "calc": {
                closePanel.run();
                if (go(c, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))) return false;
                PackageManager pm = c.getPackageManager();
                for (String p : new String[]{"com.sec.android.app.popupcalculator", "com.google.android.calculator", "com.android.calculator2"}) {
                    Intent i = pm.getLaunchIntentForPackage(p);
                    if (i != null && go(c, i)) return false;
                }
                toast(c, "No calculator app found.");
                return false;
            }
            case "camera":
                closePanel.run();
                go(c, new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
                return false;
            case "wifi":
                closePanel.run();
                if (!go(c, new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))) go(c, new Intent(Settings.ACTION_WIFI_SETTINGS));
                return false;
            case "bt":
                closePanel.run();
                go(c, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                return false;
            case "volume":
                closePanel.run();
                c.getSystemService(AudioManager.class).adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI);
                return false;
            case "settings":
                closePanel.run();
                go(c, new Intent(Settings.ACTION_SETTINGS));
                return false;
        }
        return false;
    }

    static void call(Context c, String number) {
        boolean can = c.checkSelfPermission(android.Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        go(c, new Intent(can ? Intent.ACTION_CALL : Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)));
    }

    static void text(Context c, String number) { go(c, new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))); }

    static boolean go(Context c, Intent i) {
        try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
        catch (ActivityNotFoundException | SecurityException e) { return false; }
    }

    static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_LONG).show(); }
}
