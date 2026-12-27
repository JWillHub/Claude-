package io.github.jwillhub.beam;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

// Beam's home screen widgets. Four of them, all built here:
//   Rail, wide:        app, app, power, app, app in one glass rail
//   Rail, small:       two apps over a power button over two apps
//   Just apps, square: four app logos on glass
//   Just apps, wide:   four app logos in a row on glass
// Each widget is set to one TV when it's placed (BeamWidgetSetup); its logos are that TV's first four favorites in Beam.
// A logo opens that app straight on the TV; one tap on power turns the TV on or off, and the ring shows which
// (red: on, grey: off, as last seen).
// The app hands over the saved TVs and favorites (TvNetPlugin.syncWidget).
public class BeamWidget extends AppWidgetProvider {
    static final String PREFS = "beam_widget";
    static final String ACTION = "io.github.jwillhub.beam.WIDGET_PRESS";

    enum Kind {
        RAIL_WIDE(BeamWidget.class, R.layout.beam_w_rail_wide, true, true),
        RAIL_SMALL(BeamRailSmall.class, R.layout.beam_w_rail_small, true, true),
        APPS_SQUARE(BeamAppsSquare.class, R.layout.beam_w_apps_square, false, false),
        APPS_WIDE(BeamAppsWide.class, R.layout.beam_w_apps_wide, false, false);
        final Class<?> cls; final int layout; final boolean power, round;
        Kind(Class<?> cls, int layout, boolean power, boolean round) { this.cls = cls; this.layout = layout; this.power = power; this.round = round; }
    }
    Kind kind() { return Kind.RAIL_WIDE; }

    private static final int[] SLOT = { R.id.bw_s0, R.id.bw_s1, R.id.bw_s2, R.id.bw_s3 };
    private static final int[] IMG = { R.id.bw_a0, R.id.bw_a1, R.id.bw_a2, R.id.bw_a3 };
    private static final int[] TXT = { R.id.bw_t0, R.id.bw_t1, R.id.bw_t2, R.id.bw_t3 };

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    // A private code on every press, so only these widgets' own buttons can work the TVs
    static String secret(Context c) {
        SharedPreferences p = prefs(c);
        String s = p.getString("secret", null);
        if (s == null) {
            byte[] b = new byte[16]; new SecureRandom().nextBytes(b);
            StringBuilder sb = new StringBuilder(); for (byte x : b) sb.append(String.format("%02x", x));
            s = sb.toString(); p.edit().putString("secret", s).apply();
        }
        return s;
    }

    static JSONObject data(Context c) {
        try { return new JSONObject(prefs(c).getString("data", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    static JSONArray tvs(Context c) {
        JSONArray a = data(c).optJSONArray("tvs");
        return a == null ? new JSONArray() : a;
    }

    // The TV picked when the widget was placed; until then, the TV the app last used
    static JSONObject tvFor(Context c, int widgetId) {
        JSONArray a = tvs(c);
        if (a.length() == 0) return null;
        String want = prefs(c).getString("tv_" + widgetId, data(c).optString("cur", ""));
        for (int i = 0; i < a.length(); i++) { JSONObject t = a.optJSONObject(i); if (t != null && want.equals(t.optString("id"))) return t; }
        return a.optJSONObject(0);
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (Kind k : Kind.values()) {
            int[] ids = m.getAppWidgetIds(new ComponentName(c, k.cls));
            if (ids == null) continue;
            for (int id : ids) {
                try { m.updateAppWidget(id, build(c, id, k)); } catch (Exception ignored) {}
            }
        }
    }

    private static PendingIntent press(Context c, Kind k, int widgetId, String what, int index) {
        Intent i = new Intent(c, k.cls);
        i.setAction(ACTION);
        // Android delivers a widget's taps in its slow background line unless they're marked foreground,
        // which held each press back by several seconds
        i.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        i.putExtra("w", widgetId);
        i.putExtra("a", what);
        i.putExtra("i", index);
        i.putExtra("s", secret(c));
        return PendingIntent.getBroadcast(c, widgetId * 10 + ("power".equals(what) ? 9 : index), i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent openApp(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (i == null) i = new Intent(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, 90, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // The app's own logo picture (kept inside the app), cut round or as a rounded square, with a soft glass rim
    private static final Pattern LOGO = Pattern.compile("img/apps/[a-z0-9]+\\.png");
    static Bitmap logo(Context c, String path, boolean round) {
        if (path == null || !LOGO.matcher(path).matches()) return null;
        try (InputStream in = c.getAssets().open("public/" + path)) {
            Bitmap src = BitmapFactory.decodeStream(in);
            if (src == null) return null;
            int n = 160;
            Bitmap s = Bitmap.createScaledBitmap(src, n, n, true);
            Bitmap out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new BitmapShader(s, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            float rad = round ? n / 2f : n * 0.24f;
            cv.drawRoundRect(new RectF(0, 0, n, n), rad, rad, p);
            Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(3f);
            rim.setColor(0x38FFFFFF);
            cv.drawRoundRect(new RectF(1.5f, 1.5f, n - 1.5f, n - 1.5f), rad - 1.5f, rad - 1.5f, rim);
            return out;
        } catch (Exception e) { return null; }
    }

    static RemoteViews build(Context c, int widgetId, Kind k) {
        RemoteViews v = new RemoteViews(c.getPackageName(), k.layout);
        JSONObject t = tvFor(c, widgetId);
        JSONArray fav = t == null ? null : t.optJSONArray("fav");
        if (t == null || fav == null || fav.length() == 0) {
            v.setViewVisibility(R.id.bw_body, View.GONE);
            v.setViewVisibility(R.id.bw_empty, View.VISIBLE);
            v.setTextViewText(R.id.bw_empty, t == null ? "Add a TV in Beam" : "Pick favorite apps in Beam");
            v.setOnClickPendingIntent(R.id.bw_empty, openApp(c));
            return v;
        }
        v.setViewVisibility(R.id.bw_body, View.VISIBLE);
        v.setViewVisibility(R.id.bw_empty, View.GONE);
        for (int i = 0; i < SLOT.length; i++) {
            JSONObject q = i < fav.length() ? fav.optJSONObject(i) : null;
            if (q == null) { v.setViewVisibility(SLOT[i], View.INVISIBLE); continue; }
            v.setViewVisibility(SLOT[i], View.VISIBLE);
            Bitmap b = logo(c, q.optString("logo", ""), k.round);
            if (b != null) {
                v.setImageViewBitmap(IMG[i], b);
                v.setViewVisibility(TXT[i], View.GONE);
            } else {
                v.setImageViewResource(IMG[i], k.round ? R.drawable.beam_w_tile_round : R.drawable.beam_w_tile_sq);
                v.setTextViewText(TXT[i], q.optString("name", "App"));
                v.setViewVisibility(TXT[i], View.VISIBLE);
            }
            v.setContentDescription(SLOT[i], "Open " + q.optString("name", "app") + " on " + t.optString("name", "the TV"));
            v.setOnClickPendingIntent(SLOT[i], press(c, k, widgetId, "app", i));
        }
        if (k.power) {
            boolean off = "off".equals(prefs(c).getString("pw_" + t.optString("id"), ""));
            v.setInt(R.id.bw_power, "setBackgroundResource", off ? R.drawable.beam_w_power_off : R.drawable.beam_w_power);
            v.setContentDescription(R.id.bw_power, "Power for " + t.optString("name", "the TV") + (off ? ", off" : ""));
            v.setOnClickPendingIntent(R.id.bw_power, press(c, k, widgetId, "power", 0));
        }
        return v;
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) {
            try { m.updateAppWidget(id, build(c, id, kind())); } catch (Exception ignored) {}
        }
    }

    @Override
    public void onDeleted(Context c, int[] ids) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (int id : ids) e.remove("tv_" + id);
        e.apply();
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        super.onReceive(c, intent);
        if (!ACTION.equals(intent.getAction())) return;
        if (!secret(c).equals(intent.getStringExtra("s"))) return;
        final int widgetId = intent.getIntExtra("w", -1);
        final String what = intent.getStringExtra("a");
        final int index = intent.getIntExtra("i", -1);
        final Context app = c.getApplicationContext();
        final JSONObject t = tvFor(app, widgetId);
        if (t == null || what == null) { say(app, "Add a TV in Beam first"); return; }
        buzz(app);
        final PendingResult done = goAsync();
        new Thread(() -> {
            try {
                if ("power".equals(what)) power(app, widgetId, t);
                else {
                    JSONArray fav = t.optJSONArray("fav");
                    JSONObject q = fav == null ? null : fav.optJSONObject(index);
                    if (q != null) openOnTv(app, t, q);
                }
            } finally { done.finish(); }
        }).start();
    }

    private static void buzz(Context c) {
        if (!data(c).optBoolean("hap", true)) return;
        try {
            Vibrator vb = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (vb == null) return;
            if (Build.VERSION.SDK_INT >= 29) vb.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
            else vb.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (Exception ignored) {}
    }

    private static void say(Context c, String msg) {
        new Handler(Looper.getMainLooper()).post(() -> {
            try { Toast.makeText(c, msg, Toast.LENGTH_SHORT).show(); } catch (Exception ignored) {}
        });
    }

    // ---------- talking to the TV ----------

    private static String rokuBase(JSONObject t) { return "http://" + t.optString("ip") + ":8060"; }
    private static String vizioBase(JSONObject t) { int p = t.optInt("port", 0); return "https://" + t.optString("ip") + ":" + (p > 0 ? p : 7345); }

    private static Map<String, String> vizioHeaders(JSONObject t) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/json");
        h.put("AUTH", t.optString("token", ""));
        return h;
    }

    private static boolean vizioOk(TvNetPlugin.Resp r, Context c, String name) {
        String x = new String(r.body, StandardCharsets.UTF_8).toUpperCase();
        if (r.status == 401 || r.status == 403 || x.contains("REQUIRES_PAIRING") || x.contains("DENIED")) { say(c, "Pair " + name + " again in Beam"); return false; }
        return true;
    }

    // On: "on", standby: "off", can't tell: ""
    private static String powerState(JSONObject t) {
        try {
            if ("roku".equals(t.optString("kind"))) {
                TvNetPlugin.Resp r = TvNetPlugin.http(rokuBase(t) + "/query/device-info", "GET", null, null, 1500);
                Matcher m = Pattern.compile("<power-mode>([^<]*)</power-mode>").matcher(new String(r.body, StandardCharsets.UTF_8));
                if (m.find()) return "PowerOn".equals(m.group(1)) ? "on" : "off";
            } else {
                TvNetPlugin.Resp r = TvNetPlugin.http(vizioBase(t) + "/state/device/power_mode", "GET", vizioHeaders(t), null, 1500);
                Matcher m = Pattern.compile("\"VALUE\"\\s*:\\s*(\\d)").matcher(new String(r.body, StandardCharsets.UTF_8));
                if (m.find()) return "1".equals(m.group(1)) ? "on" : "off";
            }
        } catch (Exception ignored) {}
        return "";
    }

    // One tap: on if it's off, off if it's on. If the TV doesn't say which, send the toggle key.
    private static void power(Context c, int widgetId, JSONObject t) {
        String name = t.optString("name", "the TV");
        boolean roku = "roku".equals(t.optString("kind"));
        if (!roku && t.optString("token", "").isEmpty()) { say(c, "Pair " + name + " in Beam first"); return; }
        try {
            String st = powerState(t);
            String now;
            if (roku) {
                String key = "on".equals(st) ? "PowerOff" : "off".equals(st) ? "PowerOn" : "Power";
                TvNetPlugin.Resp r = TvNetPlugin.http(rokuBase(t) + "/keypress/" + key, "POST", null, null, 3000);
                if (r.status == 403) { say(c, "The Roku is blocking phone control. Beam's settings say how to fix it"); return; }
                if (r.status >= 400 && !"Power".equals(key)) r = TvNetPlugin.http(rokuBase(t) + "/keypress/Power", "POST", null, null, 3000);
                if (r.status >= 400) { say(c, name + " didn't take the power press"); return; }
            } else {
                int code = "on".equals(st) ? 0 : "off".equals(st) ? 1 : 2;
                String body = "{\"KEYLIST\":[{\"CODESET\":11,\"CODE\":" + code + ",\"ACTION\":\"KEYPRESS\"}]}";
                TvNetPlugin.Resp r = TvNetPlugin.http(vizioBase(t) + "/key_command/", "PUT", vizioHeaders(t), body, 3500);
                if (!vizioOk(r, c, name)) return;
                String x = new String(r.body, StandardCharsets.UTF_8).toUpperCase();
                if (r.status >= 400 || (x.contains("\"RESULT\"") && !x.contains("SUCCESS"))) { say(c, name + " didn't take the power press"); return; }
            }
            now = "on".equals(st) ? "off" : "off".equals(st) ? "on" : "";
            say(c, "on".equals(now) ? "Turning on " + name : "off".equals(now) ? "Turning off " + name : "Power sent to " + name);
            prefs(c).edit().putString("pw_" + t.optString("id"), now).apply();
            updateAll(c);
        } catch (Exception e) {
            say(c, "Can't reach " + name + ". Is the phone on the home Wi-Fi?");
        }
    }

    // A favorite: an app (or an input) opened straight on the TV
    private static void openOnTv(Context c, JSONObject t, JSONObject q) {
        String name = t.optString("name", "the TV");
        String label = q.optString("name", "it");
        try {
            if ("roku".equals(t.optString("kind"))) {
                String id = q.optString("id", "");
                if (id.isEmpty()) return;
                TvNetPlugin.Resp r = TvNetPlugin.http(rokuBase(t) + "/launch/" + java.net.URLEncoder.encode(id, "UTF-8"), "POST", null, null, 4000);
                if (r.status == 403) { say(c, "The Roku is blocking phone control. Beam's settings say how to fix it"); return; }
                if (r.status >= 400) { say(c, name + " couldn't open " + label); return; }
            } else {
                if (t.optString("token", "").isEmpty()) { say(c, "Pair " + name + " in Beam first"); return; }
                if ("input".equals(q.optString("type"))) {
                    String path = vizioBase(t) + "/menu_native/dynamic/tv_settings/devices/current_input";
                    TvNetPlugin.Resp cur = TvNetPlugin.http(path, "GET", vizioHeaders(t), null, 3000);
                    Matcher m = Pattern.compile("\"HASHVAL\"\\s*:\\s*(\\d+)").matcher(new String(cur.body, StandardCharsets.UTF_8));
                    long hash = m.find() ? Long.parseLong(m.group(1)) : 0;
                    JSONObject body = new JSONObject().put("REQUEST", "MODIFY").put("VALUE", q.optString("id")).put("HASHVAL", hash);
                    if (!vizioOk(TvNetPlugin.http(path, "PUT", vizioHeaders(t), body.toString(), 3500), c, name)) return;
                } else {
                    JSONObject val = new JSONObject().put("MESSAGE", JSONObject.NULL).put("NAME_SPACE", q.optInt("ns", 0)).put("APP_ID", q.optString("id"));
                    String body = new JSONObject().put("VALUE", val).toString();
                    if (!vizioOk(TvNetPlugin.http(vizioBase(t) + "/app/launch", "PUT", vizioHeaders(t), body, 4000), c, name)) return;
                }
            }
            say(c, "Opening " + label + " on " + name);
        } catch (Exception e) {
            say(c, "Can't reach " + name + ". Is the phone on the home Wi-Fi?");
        }
    }
}
