package io.github.jwillhub.tiles;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.app.role.RoleManager;
import android.bluetooth.BluetoothAdapter;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.media.AudioManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.provider.Telephony;
import android.view.HapticFeedbackConstants;
import android.webkit.WebView;
import androidx.activity.result.ActivityResult;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.FileProvider;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

// Everything Tiles does on the phone: the app list and icons, opening apps, Android's settings pages,
// wallpaper, widgets (the Today panel), notification dots, locking the screen, backups and updates.
@CapacitorPlugin(name = "Tiles")
public class LauncherPlugin extends Plugin {
    static final String PREFS = "tiles";
    static final String REL = "https://github.com/JWillHub/Claude-/releases/download/launcher-latest/";
    static volatile LauncherPlugin instance;

    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private LauncherApps.Callback appsCallback;

    @Override
    public void load() {
        instance = this;
        try {
            LauncherApps la = launcherApps();
            appsCallback = new LauncherApps.Callback() {
                @Override public void onPackageRemoved(String p, UserHandle u) { appsChanged(); }
                @Override public void onPackageAdded(String p, UserHandle u) { appsChanged(); }
                @Override public void onPackageChanged(String p, UserHandle u) { appsChanged(); }
                @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { appsChanged(); }
                @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { appsChanged(); }
            };
            la.registerCallback(appsCallback, main);
        } catch (Exception ignored) {}
        ShuffleReceiver.arm(getContext());
    }

    private LauncherApps launcherApps() { return (LauncherApps) getContext().getSystemService(Context.LAUNCHER_APPS_SERVICE); }
    private SharedPreferences prefs() { return getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    private Runnable pendingApps;
    private void appsChanged() {
        if (pendingApps != null) main.removeCallbacks(pendingApps);
        pendingApps = () -> notifyListeners("appsChanged", new JSObject());
        main.postDelayed(pendingApps, 600);
    }

    void sendHome(boolean already) { JSObject o = new JSObject(); o.put("already", already); notifyListeners("home", o); }
    void sendResume() { notifyListeners("resume", new JSObject()); }
    void sendBadges() { main.post(() -> notifyListeners("badges", badgeObject())); }

    private JSObject badgeObject() {
        JSObject o = new JSObject();
        JSObject m = new JSObject();
        for (Map.Entry<String, Integer> e : BadgeListener.counts.entrySet()) m.put(e.getKey(), e.getValue());
        o.put("counts", m);
        o.put("connected", BadgeListener.connected);
        return o;
    }

    private void start(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity a = getActivity();
        if (a != null) a.startActivity(i); else getContext().startActivity(i);
    }

    // ---------- apps ----------

    @PluginMethod
    public void getApps(PluginCall call) {
        bg.execute(() -> {
            try {
                Context ctx = getContext();
                PackageManager pm = ctx.getPackageManager();
                List<LauncherActivityInfo> list = launcherApps().getActivityList(null, Process.myUserHandle());
                File dir = new File(ctx.getFilesDir(), "icons");
                if (!dir.exists()) dir.mkdirs();
                int size = Math.round(ctx.getResources().getDisplayMetrics().density * 54);
                JSArray arr = new JSArray();
                Set<String> keep = new HashSet<>();
                String self = ctx.getPackageName();
                for (LauncherActivityInfo info : list) {
                    ComponentName cn = info.getComponentName();
                    String pkg = cn.getPackageName();
                    String key = cn.flattenToShortString();
                    long upd = 0;
                    try { upd = pm.getPackageInfo(pkg, 0).lastUpdateTime; } catch (Exception ignored) {}
                    String fname = Integer.toHexString(key.hashCode()) + "_" + Long.toString(upd, 36) + ".png";
                    File f = new File(dir, fname);
                    keep.add(fname);
                    if (!f.exists()) {
                        try {
                            Drawable d = info.getIcon(0);
                            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                            Canvas c = new Canvas(b);
                            d.setBounds(0, 0, size, size);
                            d.draw(c);
                            try (FileOutputStream out = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
                        } catch (Exception ignored) {}
                    }
                    JSObject o = new JSObject();
                    o.put("key", key);
                    o.put("pkg", pkg);
                    o.put("label", String.valueOf(info.getLabel()));
                    o.put("icon", f.getAbsolutePath());
                    o.put("installed", info.getFirstInstallTime());
                    o.put("self", pkg.equals(self));
                    arr.put(o);
                }
                File[] old = dir.listFiles();
                if (old != null) for (File x : old) if (!keep.contains(x.getName())) x.delete();
                JSObject r = new JSObject();
                r.put("apps", arr);
                call.resolve(r);
            } catch (Exception e) {
                call.reject("Couldn't read the app list: " + e.getMessage());
            }
        });
    }

    // The phone's usual Phone, Messages, Camera and browser apps, for the first home layout
    @PluginMethod
    public void defaults(PluginCall call) {
        PackageManager pm = getContext().getPackageManager();
        JSObject r = new JSObject();
        r.put("dial", resolvePkg(pm, new Intent(Intent.ACTION_DIAL)));
        r.put("camera", resolvePkg(pm, new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)));
        r.put("browser", resolvePkg(pm, new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))));
        r.put("clock", resolvePkg(pm, new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
        try { r.put("sms", Telephony.Sms.getDefaultSmsPackage(getContext())); } catch (Exception e) { r.put("sms", ""); }
        call.resolve(r);
    }

    private String resolvePkg(PackageManager pm, Intent i) {
        try {
            ResolveInfo ri = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null) return ri.activityInfo.packageName;
        } catch (Exception ignored) {}
        return "";
    }

    @PluginMethod
    public void launch(PluginCall call) {
        String key = call.getString("key", "");
        ComponentName cn = ComponentName.unflattenFromString(key);
        if (cn == null) { call.reject("No app"); return; }
        Activity a = getActivity();
        android.os.Bundle opts = null;
        Rect bounds = null;
        try {
            Double x = call.getDouble("x"), y = call.getDouble("y"), w = call.getDouble("w"), h = call.getDouble("h");
            WebView web = getBridge().getWebView();
            if (x != null && y != null && w != null && h != null && web != null) {
                float d = getContext().getResources().getDisplayMetrics().density;
                int px = (int) (x * d), py = (int) (y * d), pw = Math.max(1, (int) (w * d)), ph = Math.max(1, (int) (h * d));
                opts = ActivityOptions.makeClipRevealAnimation(web, px, py, pw, ph).toBundle();
                int[] loc = new int[2];
                web.getLocationOnScreen(loc);
                bounds = new Rect(loc[0] + px, loc[1] + py, loc[0] + px + pw, loc[1] + py + ph);
            }
        } catch (Exception ignored) {}
        try {
            launcherApps().startMainActivity(cn, Process.myUserHandle(), bounds, opts);
            call.resolve();
        } catch (Exception e) {
            try {
                Intent i = getContext().getPackageManager().getLaunchIntentForPackage(cn.getPackageName());
                if (i == null) throw new Exception("not found");
                start(i);
                call.resolve();
            } catch (Exception e2) {
                call.reject("That app couldn't be opened");
            }
        }
    }

    @PluginMethod
    public void appInfo(PluginCall call) {
        ComponentName cn = ComponentName.unflattenFromString(call.getString("key", ""));
        try {
            if (cn != null) launcherApps().startAppDetailsActivity(cn, Process.myUserHandle(), null, null);
            else {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + call.getString("pkg", getContext().getPackageName())));
                start(i);
            }
            call.resolve();
        } catch (Exception e) { call.reject("Couldn't open app info"); }
    }

    @PluginMethod
    public void uninstall(PluginCall call) {
        try {
            Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + call.getString("pkg", "")));
            start(i);
            call.resolve();
        } catch (Exception e) { call.reject("Couldn't uninstall that app"); }
    }

    // ---------- Android's own pages ----------

    // tries: [{action, data?, pkg?, self?}] tried in order; the main Settings page if none opens
    @PluginMethod
    public void openSettings(PluginCall call) {
        PackageManager pm = getContext().getPackageManager();
        JSArray tries = call.getArray("tries", new JSArray());
        for (int n = 0; n < tries.length(); n++) {
            try {
                JSONObject t = tries.getJSONObject(n);
                Intent i = null;
                if (t.has("pkg")) i = pm.getLaunchIntentForPackage(t.getString("pkg"));
                else if (t.has("action")) {
                    i = new Intent(t.getString("action"));
                    if (t.optBoolean("self")) i.setData(Uri.parse("package:" + getContext().getPackageName()));
                    else if (t.has("data")) i.setData(Uri.parse(t.getString("data")));
                    if (t.has("category")) i.addCategory(t.getString("category"));
                }
                if (i != null && i.resolveActivity(pm) != null) {
                    start(i);
                    JSObject r = new JSObject();
                    r.put("opened", n);
                    call.resolve(r);
                    return;
                }
            } catch (Exception ignored) {}
        }
        try { start(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {}
        JSObject r = new JSObject();
        r.put("opened", -1);
        call.resolve(r);
    }

    // what: alarms | calendar | web (url)
    @PluginMethod
    public void openSpecial(PluginCall call) {
        String what = call.getString("what", "");
        try {
            Intent i;
            if ("alarms".equals(what)) i = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
            else if ("calendar".equals(what)) i = new Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/" + System.currentTimeMillis()));
            else i = new Intent(Intent.ACTION_VIEW, Uri.parse(call.getString("url", "https://www.google.com")));
            start(i);
            call.resolve();
        } catch (Exception e) { call.reject("Nothing on your phone opens that"); }
    }

    // which: notifications | quick
    @PluginMethod
    public void expand(PluginCall call) {
        try {
            Object sbs = getContext().getSystemService("statusbar");
            Class<?> c = Class.forName("android.app.StatusBarManager");
            c.getMethod("quick".equals(call.getString("which")) ? "expandSettingsPanel" : "expandNotificationsPanel").invoke(sbs);
            call.resolve();
        } catch (Exception e) { call.reject("Your phone didn't allow that"); }
    }

    @PluginMethod
    public void lockScreen(PluginCall call) {
        JSObject r = new JSObject();
        LockService s = LockService.instance;
        r.put("locked", s != null && s.lock());
        call.resolve(r);
    }

    @PluginMethod
    public void haptic(PluginCall call) {
        String kind = call.getString("kind", "tick");
        main.post(() -> {
            try {
                WebView w = getBridge().getWebView();
                int k = "long".equals(kind) ? HapticFeedbackConstants.LONG_PRESS
                        : (Build.VERSION.SDK_INT >= 23 ? HapticFeedbackConstants.CONTEXT_CLICK : HapticFeedbackConstants.VIRTUAL_KEY);
                w.performHapticFeedback(k);
            } catch (Exception ignored) {}
        });
        call.resolve();
    }

    @PluginMethod
    public void setRotate(PluginCall call) {
        prefs().edit().putBoolean("rotate", Boolean.TRUE.equals(call.getBoolean("on", false))).apply();
        main.post(() -> { Activity a = getActivity(); if (a instanceof MainActivity) ((MainActivity) a).applyOrientation(); });
        call.resolve();
    }

    @PluginMethod
    public void getInsets(PluginCall call) {
        JSObject r = new JSObject();
        r.put("top", MainActivity.top); r.put("bottom", MainActivity.bottom);
        r.put("left", MainActivity.left); r.put("right", MainActivity.right); r.put("ime", MainActivity.ime);
        call.resolve(r);
    }

    // ---------- status for tiles, quick tiles and settings ----------

    @PluginMethod
    public void getStatus(PluginCall call) {
        Context ctx = getContext();
        JSObject r = new JSObject();
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            AlarmManager.AlarmClockInfo next = am.getNextAlarmClock();
            r.put("alarm", next != null ? next.getTriggerTime() : 0);
        } catch (Exception e) { r.put("alarm", 0); }
        try {
            Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            r.put("battery", level >= 0 ? Math.round(level * 100f / scale) : -1);
            r.put("charging", st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL);
        } catch (Exception e) { r.put("battery", -1); }
        r.put("isDefault", isDefault());
        r.put("notifAccess", NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.getPackageName()));
        r.put("lockAccess", lockEnabled());
        try {
            r.put("build", ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName);
        } catch (Exception e) { r.put("build", "?"); }
        r.put("badges", badgeObject());
        call.resolve(r);
    }

    @PluginMethod
    public void getWallColors(PluginCall call) {
        JSArray a = new JSArray();
        try {
            if (Build.VERSION.SDK_INT >= 27) {
                WallpaperColors wc = WallpaperManager.getInstance(getContext()).getWallpaperColors(WallpaperManager.FLAG_SYSTEM);
                if (wc != null) {
                    if (wc.getPrimaryColor() != null) a.put(String.format("#%06X", 0xFFFFFF & wc.getPrimaryColor().toArgb()));
                    if (wc.getSecondaryColor() != null) a.put(String.format("#%06X", 0xFFFFFF & wc.getSecondaryColor().toArgb()));
                    if (wc.getTertiaryColor() != null) a.put(String.format("#%06X", 0xFFFFFF & wc.getTertiaryColor().toArgb()));
                }
            }
        } catch (Exception ignored) {}
        JSObject r = new JSObject();
        r.put("colors", a);
        call.resolve(r);
    }

    @PluginMethod
    public void getQuick(PluginCall call) {
        Context ctx = getContext();
        JSObject r = new JSObject();
        try { r.put("wifi", ((WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE)).isWifiEnabled()); } catch (Exception e) { r.put("wifi", JSObject.NULL); }
        try { BluetoothAdapter b = BluetoothAdapter.getDefaultAdapter(); r.put("bt", b != null && b.isEnabled()); } catch (Exception e) { r.put("bt", JSObject.NULL); }
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            int v = am.getStreamVolume(AudioManager.STREAM_RING), m = am.getStreamMaxVolume(AudioManager.STREAM_RING);
            r.put("volume", m > 0 ? Math.round(v * 100f / m) : 0);
            r.put("ringer", am.getRingerMode());
        } catch (Exception e) { r.put("volume", -1); }
        try {
            boolean auto = Settings.System.getInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
            r.put("autoBright", auto);
        } catch (Exception e) { r.put("autoBright", JSObject.NULL); }
        int night = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        r.put("dark", night == Configuration.UI_MODE_NIGHT_YES);
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            r.put("dnd", nm.getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL);
        } catch (Exception e) { r.put("dnd", JSObject.NULL); }
        call.resolve(r);
    }

    @PluginMethod
    public void getBadges(PluginCall call) { call.resolve(badgeObject()); }

    private boolean isDefault() {
        try {
            Intent h = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = getContext().getPackageManager().resolveActivity(h, PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null && getContext().getPackageName().equals(ri.activityInfo.packageName);
        } catch (Exception e) { return false; }
    }

    private boolean lockEnabled() {
        try {
            String on = Settings.Secure.getString(getContext().getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (on == null) return false;
            String me = new ComponentName(getContext(), LockService.class).flattenToString();
            String meShort = new ComponentName(getContext(), LockService.class).flattenToShortString();
            for (String s : on.split(":")) if (s.equalsIgnoreCase(me) || s.equalsIgnoreCase(meShort)) return true;
        } catch (Exception ignored) {}
        return false;
    }

    // Asks Android to make Tiles the home app (its own yes/no box), or opens the Default apps page
    @PluginMethod
    public void makeDefault(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 29 && !Boolean.TRUE.equals(call.getBoolean("page", false))) {
            try {
                RoleManager rm = getContext().getSystemService(RoleManager.class);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    startActivityForResult(call, rm.createRequestRoleIntent(RoleManager.ROLE_HOME), "roleDone");
                    return;
                }
            } catch (Exception ignored) {}
        }
        try { start(new Intent(Settings.ACTION_HOME_SETTINGS)); }
        catch (Exception e) { try { start(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {} }
        JSObject r = new JSObject();
        r.put("page", true);
        call.resolve(r);
    }

    @ActivityCallback
    private void roleDone(PluginCall call, ActivityResult result) {
        if (call == null) return;
        JSObject r = new JSObject();
        r.put("isDefault", isDefault());
        call.resolve(r);
    }

    @PluginMethod
    public void openNotifAccess(PluginCall call) {
        try {
            Intent i;
            if (Build.VERSION.SDK_INT >= 30) {
                i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS);
                i.putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, new ComponentName(getContext(), BadgeListener.class).flattenToString());
                if (i.resolveActivity(getContext().getPackageManager()) == null) i = new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
            } else i = new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
            start(i);
        } catch (Exception e) { try { start(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); } catch (Exception ignored) {} }
        call.resolve();
    }

    @PluginMethod
    public void openAccessibility(PluginCall call) {
        try { start(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception ignored) {}
        call.resolve();
    }

    // ---------- Today panel (widgets) ----------

    @PluginMethod
    public void openToday(PluginCall call) {
        main.post(() -> {
            Activity a = getActivity();
            if (a == null) return;
            Intent i = new Intent(a, TodayActivity.class);
            if (Boolean.TRUE.equals(call.getBoolean("add", false))) i.putExtra("add", true);
            a.startActivity(i);
            a.overridePendingTransition(R.anim.tiles_slide_in_left, R.anim.tiles_stay);
        });
        call.resolve();
    }

    // ---------- wallpaper ----------

    @PluginMethod
    public void pickImage(PluginCall call) {
        Intent i;
        if (Build.VERSION.SDK_INT >= 33) i = new Intent(MediaStore.ACTION_PICK_IMAGES);
        else { i = new Intent(Intent.ACTION_GET_CONTENT); i.setType("image/*"); i.addCategory(Intent.CATEGORY_OPENABLE); }
        try { startActivityForResult(call, i, "picked"); }
        catch (Exception e) {
            Intent g = new Intent(Intent.ACTION_GET_CONTENT);
            g.setType("image/*");
            try { startActivityForResult(call, g, "picked"); } catch (Exception e2) { call.reject("No photo picker on this phone"); }
        }
    }

    @ActivityCallback
    private void picked(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null || result.getData().getData() == null) {
            JSObject r = new JSObject(); r.put("cancelled", true); call.resolve(r); return;
        }
        final Uri uri = result.getData().getData();
        bg.execute(() -> {
            try {
                File f = Wall.savePick(getContext(), uri);
                JSObject r = new JSObject();
                r.put("path", f.getAbsolutePath());
                call.resolve(r);
            } catch (Exception e) { call.reject(e.getMessage() != null ? e.getMessage() : "That picture couldn't be opened"); }
        });
    }

    @PluginMethod
    public void listPicks(PluginCall call) {
        JSArray a = new JSArray();
        for (File f : Wall.picks(getContext())) a.put(f.getAbsolutePath());
        JSObject r = new JSObject();
        r.put("paths", a);
        call.resolve(r);
    }

    @PluginMethod
    public void removePick(PluginCall call) {
        String p = call.getString("path", "");
        File f = new File(p);
        if (f.getParentFile() != null && f.getParentFile().equals(Wall.dir(getContext()))) f.delete();
        call.resolve();
    }

    // path or color, which: home | lock | both, blur 0-25
    @PluginMethod
    public void setWallpaper(PluginCall call) {
        final String path = call.getString("path", null);
        final String colorStr = call.getString("color", "#3A3F46");
        final String which = call.getString("which", "both");
        final int blur = call.getInt("blur", 0);
        bg.execute(() -> {
            try {
                int color = Color.parseColor(colorStr);
                Wall.apply(getContext(), path, color, which, blur);
                call.resolve();
            } catch (Exception e) { call.reject("The wallpaper couldn't be set" + (e.getMessage() != null ? ": " + e.getMessage() : "")); }
        });
    }

    @PluginMethod
    public void systemWallpaper(PluginCall call) {
        try {
            Intent i = Intent.createChooser(new Intent(Intent.ACTION_SET_WALLPAPER), "Pick a wallpaper");
            start(i);
            call.resolve();
        } catch (Exception e) { call.reject("No wallpaper picker on this phone"); }
    }

    @PluginMethod
    public void setShuffle(PluginCall call) {
        prefs().edit()
                .putBoolean("shuffle", Boolean.TRUE.equals(call.getBoolean("on", false)))
                .putString("shuffleWhich", call.getString("which", "both"))
                .putInt("shuffleBlur", call.getInt("blur", 0))
                .apply();
        ShuffleReceiver.arm(getContext());
        call.resolve();
    }

    // ---------- hidden apps lock ----------

    @PluginMethod
    public void unlock(PluginCall call) {
        if (Build.VERSION.SDK_INT < 28) { JSObject r = new JSObject(); r.put("ok", true); r.put("none", true); call.resolve(r); return; }
        main.post(() -> {
            try {
                Activity a = getActivity();
                BiometricPrompt.Builder b = new BiometricPrompt.Builder(a)
                        .setTitle(call.getString("title", "Unlock hidden apps"))
                        .setSubtitle("Use your fingerprint or screen lock");
                if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
                else if (Build.VERSION.SDK_INT >= 29) b.setDeviceCredentialAllowed(true);
                else b.setNegativeButton("Cancel", a.getMainExecutor(), (d, w) -> { JSObject r = new JSObject(); r.put("ok", false); call.resolve(r); });
                b.build().authenticate(new CancellationSignal(), a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult res) {
                        JSObject r = new JSObject(); r.put("ok", true); call.resolve(r);
                    }
                    @Override public void onAuthenticationError(int code, CharSequence msg) {
                        JSObject r = new JSObject(); r.put("ok", false); r.put("code", code); r.put("msg", String.valueOf(msg)); call.resolve(r);
                    }
                });
            } catch (Exception e) {
                JSObject r = new JSObject(); r.put("ok", false); r.put("code", -1); r.put("msg", String.valueOf(e.getMessage())); call.resolve(r);
            }
        });
    }

    // ---------- backups ----------

    private File backupDir() {
        File d = new File(getContext().getFilesDir(), "backups");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    @PluginMethod
    public void saveBackup(PluginCall call) {
        String text = call.getString("text", "");
        try {
            String name = "tiles-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".json";
            try (OutputStream out = new FileOutputStream(new File(backupDir(), name))) { out.write(text.getBytes(StandardCharsets.UTF_8)); }
            File[] fs = backupDir().listFiles();
            if (fs != null && fs.length > 12) {
                Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                for (int i = 12; i < fs.length; i++) fs[i].delete();
            }
            JSObject r = new JSObject(); r.put("name", name); call.resolve(r);
        } catch (Exception e) { call.reject("The backup couldn't be saved"); }
    }

    @PluginMethod
    public void listBackups(PluginCall call) {
        JSArray a = new JSArray();
        File[] fs = backupDir().listFiles((d, n) -> n.endsWith(".json"));
        if (fs != null) {
            Arrays.sort(fs, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
            for (File f : fs) { JSObject o = new JSObject(); o.put("name", f.getName()); o.put("time", f.lastModified()); a.put(o); }
        }
        JSObject r = new JSObject(); r.put("backups", a); call.resolve(r);
    }

    @PluginMethod
    public void readBackup(PluginCall call) {
        String name = call.getString("name", "");
        if (name.contains("/") || name.contains("..")) { call.reject("Bad name"); return; }
        try { JSObject r = new JSObject(); r.put("text", readAll(new FileInputStream(new File(backupDir(), name)))); call.resolve(r); }
        catch (Exception e) { call.reject("That backup couldn't be read"); }
    }

    @PluginMethod
    public void shareBackup(PluginCall call) {
        try {
            File d = new File(getContext().getCacheDir(), "share");
            if (!d.exists()) d.mkdirs();
            File f = new File(d, "tiles-layout.json");
            try (OutputStream out = new FileOutputStream(f)) { out.write(call.getString("text", "").getBytes(StandardCharsets.UTF_8)); }
            Uri uri = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".files", f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("application/json");
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            start(Intent.createChooser(i, "Share your Tiles layout"));
            call.resolve();
        } catch (Exception e) { call.reject("Couldn't share the file"); }
    }

    @PluginMethod
    public void pickBackupFile(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(call, i, "backupPicked"); } catch (Exception e) { call.reject("No file picker on this phone"); }
    }

    @ActivityCallback
    private void backupPicked(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null || result.getData().getData() == null) {
            JSObject r = new JSObject(); r.put("cancelled", true); call.resolve(r); return;
        }
        try {
            InputStream in = getContext().getContentResolver().openInputStream(result.getData().getData());
            JSObject r = new JSObject(); r.put("text", readAll(in)); call.resolve(r);
        } catch (Exception e) { call.reject("That file couldn't be read"); }
    }

    private static String readAll(InputStream in) throws IOException {
        try (InputStream i = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384];
            int n, total = 0;
            while ((n = i.read(buf)) > 0) { out.write(buf, 0, n); total += n; if (total > 4 * 1024 * 1024) throw new IOException("too big"); }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    // ---------- updates ----------

    @PluginMethod
    public void openUrl(PluginCall call) {
        try { start(new Intent(Intent.ACTION_VIEW, Uri.parse(call.getString("url", REL + "launcher.apk")))); call.resolve(); }
        catch (Exception e) { call.reject("No browser on this phone"); }
    }

    // Downloads the newest APK into the app's cache and opens Android's installer
    @PluginMethod
    public void installUpdate(PluginCall call) {
        Context ctx = getContext();
        if (Build.VERSION.SDK_INT >= 26 && !ctx.getPackageManager().canRequestPackageInstalls()) {
            start(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.getPackageName())));
            JSObject r = new JSObject(); r.put("needsPermission", true); call.resolve(r);
            return;
        }
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                File dir = new File(ctx.getCacheDir(), "updates");
                if (!dir.exists() && !dir.mkdirs()) throw new IOException("can't make the download folder");
                File apk = new File(dir, "launcher.apk");
                URL u = new URL(REL + "launcher.apk");
                int code = 0;
                for (int hop = 0; ; hop++) {
                    if (hop >= 6) throw new IOException("too many redirects");
                    c = (HttpURLConnection) u.openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(60000);
                    c.setRequestProperty("User-Agent", "Tiles-Android");
                    c.setRequestProperty("Accept", "application/octet-stream");
                    code = c.getResponseCode();
                    if (code >= 300 && code < 400) { u = new URL(u, c.getHeaderField("Location")); c.disconnect(); c = null; continue; }
                    break;
                }
                if (code != 200) throw new IOException("HTTP " + code);
                long total = c.getContentLengthLong(), got = 0;
                int last = -1;
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(apk)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        got += n;
                        int pct = total > 0 ? (int) (got * 100 / total) : -1;
                        if (pct != last) { last = pct; JSObject p = new JSObject(); p.put("pct", pct); notifyListeners("progress", p); }
                    }
                }
                if (total > 0 && got < total) throw new IOException("download was cut off");
                Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".files", apk);
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(uri, "application/vnd.android.package-archive");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                JSObject r = new JSObject(); r.put("started", true); call.resolve(r);
            } catch (Exception e) {
                call.reject("Download failed: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }
}
