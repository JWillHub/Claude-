package io.github.jwillhub.beam;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

// Beam's home screen widget: power, volume and mute for the TV it shows. Tapping the TV's name switches TVs.
// The app hands it the saved TVs (TvNetPlugin.syncWidget); the presses go straight to the TV from here.
public class BeamWidget extends AppWidgetProvider {
    static final String PREFS = "beam_widget";
    static final String ACTION = "io.github.jwillhub.beam.WIDGET_PRESS";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    // A private code on every press, so only this widget's own buttons can work the TVs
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

    // The widget keeps its own TV choice; until one is picked it shows the app's current TV
    static JSONObject currentTv(Context c) {
        JSONArray a = tvs(c);
        if (a.length() == 0) return null;
        String want = prefs(c).getString("tv", data(c).optString("cur", ""));
        for (int i = 0; i < a.length(); i++) { JSONObject t = a.optJSONObject(i); if (t != null && want.equals(t.optString("id"))) return t; }
        return a.optJSONObject(0);
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, BeamWidget.class));
        if (ids == null || ids.length == 0) return;
        RemoteViews v = build(c);
        for (int id : ids) m.updateAppWidget(id, v);
    }

    private static PendingIntent press(Context c, String key, int code) {
        Intent i = new Intent(c, BeamWidget.class);
        i.setAction(ACTION);
        i.putExtra("k", key);
        i.putExtra("s", secret(c));
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent openApp(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (i == null) i = new Intent(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, 90, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static RemoteViews build(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.beam_widget);
        JSONObject t = currentTv(c);
        int count = tvs(c).length();
        if (t == null) {
            v.setTextViewText(R.id.bw_name, "Add a TV in Beam");
            v.setViewVisibility(R.id.bw_swap, View.GONE);
            v.setOnClickPendingIntent(R.id.bw_namebox, openApp(c));
        } else {
            v.setTextViewText(R.id.bw_name, t.optString("name", "TV"));
            v.setViewVisibility(R.id.bw_swap, count > 1 ? View.VISIBLE : View.GONE);
            v.setOnClickPendingIntent(R.id.bw_namebox, count > 1 ? press(c, "swap", 1) : openApp(c));
        }
        v.setOnClickPendingIntent(R.id.bw_brand, openApp(c));
        v.setOnClickPendingIntent(R.id.bw_power, press(c, "power", 2));
        v.setOnClickPendingIntent(R.id.bw_voldown, press(c, "voldown", 3));
        v.setOnClickPendingIntent(R.id.bw_mute, press(c, "mute", 4));
        v.setOnClickPendingIntent(R.id.bw_volup, press(c, "volup", 5));
        return v;
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        RemoteViews v = build(c);
        for (int id : ids) m.updateAppWidget(id, v);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        super.onReceive(c, intent);
        if (!ACTION.equals(intent.getAction())) return;
        if (!secret(c).equals(intent.getStringExtra("s"))) return;
        final String k = intent.getStringExtra("k");
        if (k == null) return;
        final Context app = c.getApplicationContext();
        if ("swap".equals(k)) {
            JSONArray a = tvs(app);
            JSONObject t = currentTv(app);
            if (a.length() > 1 && t != null) {
                int at = 0;
                for (int i = 0; i < a.length(); i++) if (t.optString("id").equals(a.optJSONObject(i).optString("id"))) at = i;
                JSONObject next = a.optJSONObject((at + 1) % a.length());
                prefs(app).edit().putString("tv", next.optString("id")).apply();
            }
            buzz(app);
            updateAll(app);
            return;
        }
        final JSONObject t = currentTv(app);
        if (t == null) { say(app, "Add a TV in Beam first"); return; }
        buzz(app);
        final PendingResult done = goAsync();
        new Thread(() -> {
            try { sendKey(app, t, k); }
            finally { done.finish(); }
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

    private static final Map<String, String> ROKU = new LinkedHashMap<>();
    private static final Map<String, int[]> VIZIO = new LinkedHashMap<>();
    static {
        ROKU.put("volup", "VolumeUp"); ROKU.put("voldown", "VolumeDown"); ROKU.put("mute", "VolumeMute");
        VIZIO.put("volup", new int[]{5, 1}); VIZIO.put("voldown", new int[]{5, 0}); VIZIO.put("mute", new int[]{5, 4}); VIZIO.put("power", new int[]{11, 2});
    }

    private static void sendKey(Context c, JSONObject t, String k) {
        String name = t.optString("name", "the TV");
        String ip = t.optString("ip", "");
        try {
            if ("roku".equals(t.optString("kind"))) {
                String base = "http://" + ip + ":8060";
                String key = ROKU.get(k);
                if ("power".equals(k)) {
                    // Roku TVs answer even in standby: ask which way to switch
                    String pm = "";
                    try {
                        TvNetPlugin.Resp r = TvNetPlugin.http(base + "/query/device-info", "GET", null, null, 2500);
                        Matcher m = Pattern.compile("<power-mode>([^<]*)</power-mode>").matcher(new String(r.body, StandardCharsets.UTF_8));
                        if (m.find()) pm = m.group(1);
                    } catch (Exception ignored) {}
                    key = "PowerOn".equals(pm) ? "PowerOff" : (pm.isEmpty() ? "Power" : "PowerOn");
                }
                if (key == null) return;
                TvNetPlugin.Resp r = TvNetPlugin.http(base + "/keypress/" + key, "POST", null, null, 3000);
                if (r.status == 403) { say(c, "The Roku is blocking phone control. Beam's settings say how to fix it"); return; }
                if ("power".equals(k) && r.status >= 400) TvNetPlugin.http(base + "/keypress/Power", "POST", null, null, 3000);
            } else {
                String token = t.optString("token", "");
                if (token.isEmpty()) { say(c, "Pair " + name + " in Beam first"); return; }
                int[] code = VIZIO.get(k);
                if (code == null) return;
                int port = t.optInt("port", 0); if (port <= 0) port = 7345;
                Map<String, String> h = new LinkedHashMap<>();
                h.put("Content-Type", "application/json");
                h.put("AUTH", token);
                String body = "{\"KEYLIST\":[{\"CODESET\":" + code[0] + ",\"CODE\":" + code[1] + ",\"ACTION\":\"KEYPRESS\"}]}";
                TvNetPlugin.Resp r = TvNetPlugin.http("https://" + ip + ":" + port + "/key_command/", "PUT", h, body, 3500);
                String x = new String(r.body, StandardCharsets.UTF_8).toUpperCase();
                if (r.status == 401 || r.status == 403 || x.contains("REQUIRES_PAIRING") || x.contains("DENIED")) say(c, "Pair " + name + " again in Beam");
            }
        } catch (Exception e) {
            say(c, "Can't reach " + name + ". Is the phone on the home Wi-Fi?");
        }
    }
}
