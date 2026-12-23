package io.github.jwillhub.edgepanel;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.MediaStore;
import android.provider.Telephony;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Everything the user sets, kept on the phone only. */
final class Prefs {
    static final String[] TOOLS = {"flash", "timer", "shot", "calc", "camera", "wifi", "bt", "volume", "settings"};
    static final String[] TOOL_NAMES = {"Flashlight", "Timer", "Screenshot", "Calculator", "Camera", "Wi\u2011Fi", "Bluetooth", "Volume", "Settings"};
    static final int[] COLORS = {0xFF8FD8FF, 0xFFFFFFFF, 0xFFC6FF3D, 0xFFB79CFF, 0xFFFFB86B, 0xFFFF7A9A};
    static final String[] COLOR_NAMES = {"Ice blue", "White", "Lime", "Violet", "Amber", "Rose"};

    static SharedPreferences p(Context c) { return c.getSharedPreferences("edge", Context.MODE_PRIVATE); }

    static boolean on(Context c) { return p(c).getBoolean("on", true); }
    static boolean right(Context c) { return p(c).getBoolean("right", true); }
    /** where the middle of the handle sits, 0 = top of screen, 100 = bottom */
    static int pos(Context c) { return p(c).getInt("pos", 38); }
    static int len(Context c) { return p(c).getInt("len", 110); }
    static int thick(Context c) { return p(c).getInt("thick", 4); }
    static int opacity(Context c) { return p(c).getInt("opacity", 100); }
    static int color(Context c) { return p(c).getInt("color", COLORS[0]); }
    static boolean boot(Context c) { return p(c).getBoolean("boot", true); }

    static void put(Context c, String k, Object v) {
        SharedPreferences.Editor e = p(c).edit();
        if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
        else if (v instanceof Integer) e.putInt(k, (Integer) v);
        else e.putString(k, String.valueOf(v));
        e.apply();
    }

    // ---- apps ----
    static List<String> apps(Context c) {
        String s = p(c).getString("apps", null);
        if (s == null) { List<String> d = defaultApps(c); setApps(c, d); return d; }
        List<String> out = new ArrayList<>();
        PackageManager pm = c.getPackageManager();
        for (String x : s.split(";")) if (!x.isEmpty() && pm.getLaunchIntentForPackage(x) != null) out.add(x);
        return out;
    }
    static void setApps(Context c, List<String> a) { put(c, "apps", String.join(";", a)); }

    private static List<String> defaultApps(Context c) {
        PackageManager pm = c.getPackageManager();
        List<String> found = new ArrayList<>();
        Intent[] tries = {
                new Intent(Intent.ACTION_DIAL),
                new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY),
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS),
        };
        String sms = null;
        try { sms = Telephony.Sms.getDefaultSmsPackage(c); } catch (Exception ignored) { }
        for (int i = 0; i < tries.length; i++) {
            if (i == 1 && sms != null) add(pm, found, sms);
            ResolveInfo r = pm.resolveActivity(tries[i], PackageManager.MATCH_DEFAULT_ONLY);
            if (r != null && r.activityInfo != null) add(pm, found, r.activityInfo.packageName);
        }
        add(pm, found, "com.android.settings");
        return found.size() > 6 ? new ArrayList<>(found.subList(0, 6)) : found;
    }
    private static void add(PackageManager pm, List<String> l, String pkg) {
        if (pkg == null || pkg.equals("android") || l.contains(pkg)) return;
        if (pm.getLaunchIntentForPackage(pkg) != null) l.add(pkg);
    }

    // ---- people ----
    static final class Person { String name, number, photo; }
    static List<Person> people(Context c) {
        List<Person> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p(c).getString("people", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i); Person x = new Person();
                x.name = o.optString("n"); x.number = o.optString("p"); x.photo = o.optString("f", null);
                out.add(x);
            }
        } catch (Exception ignored) { }
        return out;
    }
    static void setPeople(Context c, List<Person> l) {
        JSONArray a = new JSONArray();
        try {
            for (Person x : l) {
                JSONObject o = new JSONObject(); o.put("n", x.name); o.put("p", x.number);
                if (x.photo != null) o.put("f", x.photo);
                a.put(o);
            }
        } catch (Exception ignored) { }
        put(c, "people", a.toString());
    }

    // ---- tools ----
    static List<String> tools(Context c) {
        String s = p(c).getString("tools", "flash;timer;shot;calc;camera;wifi;bt;volume");
        List<String> out = new ArrayList<>();
        for (String t : TOOLS) if (Arrays.asList(s.split(";")).contains(t)) out.add(t);
        return out;
    }
    static void setTool(Context c, String t, boolean on) {
        List<String> l = tools(c); l.remove(t); if (on) l.add(t);
        List<String> ordered = new ArrayList<>();
        for (String x : TOOLS) if (l.contains(x)) ordered.add(x);
        put(c, "tools", String.join(";", ordered));
    }
    static String toolName(String t) {
        for (int i = 0; i < TOOLS.length; i++) if (TOOLS[i].equals(t)) return TOOL_NAMES[i];
        return t;
    }
}
