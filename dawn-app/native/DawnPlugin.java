package io.github.jwillhub.dawn;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONArray;
import org.json.JSONObject;

// The bridge the app's screens use: read and change alarms and settings (kept natively, so they ring with the
// app closed), preview sounds, check what Android needs allowed, and open those settings.
@CapacitorPlugin(name = "Dawn")
public class DawnPlugin extends Plugin {

    private JSObject state() {
        Context c = getContext();
        JSObject r = new JSObject();
        try {
            r.put("alarms", new JSArray(AlarmStore.alarms(c).toString()));
            r.put("settings", JSObject.fromJSONObject(AlarmStore.settings(c)));
        } catch (Exception e) {
            r.put("alarms", new JSArray());
            r.put("settings", new JSObject());
        }
        r.put("perms", perms());
        r.put("ringing", RingService.ringingIds != null);
        JSObject calm = new JSObject();
        calm.put("kind", NoiseService.stopping ? null : NoiseService.kind);
        calm.put("volume", (double) NoiseService.volume);
        calm.put("endsAt", NoiseService.endsAt);
        calm.put("untilAlarm", NoiseService.untilAlarm);
        calm.put("kind2", NoiseService.kind2);
        calm.put("volume2", (double) NoiseService.volume2);
        r.put("calm", calm);
        return r;
    }

    private JSObject perms() {
        Context c = getContext();
        JSObject p = new JSObject();
        boolean notes = Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        if (notes) notes = ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).areNotificationsEnabled();
        p.put("notifications", notes);
        boolean full = true;
        if (Build.VERSION.SDK_INT >= 34) full = ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).canUseFullScreenIntent();
        p.put("fullScreen", full);
        p.put("exact", Scheduler.canExact(c));
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        p.put("battery", pm.isIgnoringBatteryOptimizations(c.getPackageName()));
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            p.put("alarmVolume", Math.round(100f * am.getStreamVolume(AudioManager.STREAM_ALARM) / Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_ALARM))));
        } catch (Exception e) { p.put("alarmVolume", 100); }
        return p;
    }

    @PluginMethod
    public void getState(PluginCall call) { call.resolve(state()); }

    @PluginMethod
    public void saveAlarm(PluginCall call) {
        JSObject a = call.getObject("alarm");
        if (a == null || a.optString("id", "").isEmpty()) { call.reject("No alarm"); return; }
        try {
            JSONObject o = new JSONObject(a.toString());
            o.put("lastFired", 0);
            o.put("snoozeUntil", 0);
            o.put("skip", 0);
            AlarmStore.upsert(getContext(), o);
        } catch (Exception e) { call.reject("Couldn't save"); return; }
        Scheduler.schedule(getContext());
        call.resolve(state());
    }

    @PluginMethod
    public void setOn(PluginCall call) {
        String id = call.getString("id");
        boolean on = Boolean.TRUE.equals(call.getBoolean("on", true));
        JSONObject o = id == null ? null : AlarmStore.find(getContext(), id);
        if (o != null) {
            try { o.put("on", on); o.put("snoozeUntil", 0); o.put("skip", 0); if (on) o.put("lastFired", 0); } catch (Exception ignored) {}
            AlarmStore.upsert(getContext(), o);
            Scheduler.schedule(getContext());
        }
        call.resolve(state());
    }

    // Skip just the next ring of a repeating alarm (or bring it back)
    @PluginMethod
    public void skipNext(PluginCall call) {
        String id = call.getString("id");
        JSONObject o = id == null ? null : AlarmStore.find(getContext(), id);
        if (o != null) {
            try {
                if (o.optLong("skip", 0) > System.currentTimeMillis()) o.put("skip", 0);
                else { o.put("snoozeUntil", 0); o.put("skip", AlarmStore.nextFire(o, System.currentTimeMillis())); }
            } catch (Exception ignored) {}
            AlarmStore.upsert(getContext(), o);
            Scheduler.schedule(getContext());
        }
        call.resolve(state());
    }

    @PluginMethod
    public void deleteAlarm(PluginCall call) {
        String id = call.getString("id");
        if (id != null) AlarmStore.remove(getContext(), id);
        Scheduler.schedule(getContext());
        call.resolve(state());
    }

    @PluginMethod
    public void setSettings(PluginCall call) {
        JSObject s = call.getObject("settings");
        JSONObject cur = AlarmStore.settings(getContext());
        boolean wasPaused = cur.optBoolean("paused", false);
        if (s != null) {
            java.util.Iterator<String> k = s.keys();
            while (k.hasNext()) { String key = k.next(); try { cur.put(key, s.get(key)); } catch (Exception ignored) {} }
        }
        AlarmStore.saveSettings(getContext(), cur);
        if (cur.optBoolean("paused", false) != wasPaused) AlarmStore.setPaused(getContext(), cur.optBoolean("paused", false));
        Scheduler.schedule(getContext());
        call.resolve(state());
    }

    // A test alarm a few seconds from now, with the chosen settings, so they can hear and see it for real
    @PluginMethod
    public void test(PluginCall call) {
        int secs = call.getInt("seconds", 10);
        JSObject a = call.getObject("alarm");
        try {
            JSONObject o = a != null ? new JSONObject(a.toString()) : new JSONObject();
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.add(java.util.Calendar.SECOND, secs);
            o.put("id", "test");
            o.put("h", cal.get(java.util.Calendar.HOUR_OF_DAY));
            o.put("m", cal.get(java.util.Calendar.MINUTE));
            o.put("days", new JSONArray());
            o.put("on", true);
            o.put("test", true);
            if (!o.has("label") || o.optString("label").isEmpty()) o.put("label", "Test alarm");
            o.put("lastFired", 0);
            if (AlarmStore.paused(getContext())) AlarmStore.setPaused(getContext(), false);
            o.put("snoozeUntil", cal.getTimeInMillis());   // rings at exactly now + seconds
            AlarmStore.upsert(getContext(), o);
            Scheduler.schedule(getContext());
        } catch (Exception e) { call.reject("Couldn't set the test"); return; }
        call.resolve(state());
    }

    // ---------- calming sounds ----------
    @PluginMethod
    public void calmPlay(PluginCall call) {
        Intent i = new Intent(getContext(), NoiseService.class).setAction(NoiseService.ACTION_PLAY)
            .putExtra("kind", call.getString("kind", "rain"))
            .putExtra("volume", call.getFloat("volume", 0.6f))
            .putExtra("minutes", call.getInt("minutes", 0))
            .putExtra("untilAlarm", Boolean.TRUE.equals(call.getBoolean("untilAlarm", false)))
            .putExtra("kind2", call.getString("kind2", ""))
            .putExtra("volume2", call.getFloat("volume2", 0.5f));
        try {
            if (Build.VERSION.SDK_INT >= 26) getContext().startForegroundService(i); else getContext().startService(i);
        } catch (Exception e) { call.reject("Couldn't play: " + e.getMessage()); return; }
        // the service fills in what's playing a moment later; say so now so the screen doesn't flicker
        NoiseService.kind = call.getString("kind", "rain");
        call.resolve(state());
    }

    @PluginMethod
    public void calmStop(PluginCall call) {
        if (NoiseService.playing()) {
            NoiseService.stopping = true;   // report it stopped now; the sound itself is gone within a few hundredths of a second
            try { getContext().startService(new Intent(getContext(), NoiseService.class).setAction(NoiseService.ACTION_STOP).putExtra("fadeMs", 60L)); } catch (Exception ignored) {}
        }
        call.resolve(state());
    }

    @PluginMethod
    public void calmMix(PluginCall call) {
        NoiseService.mix(getContext(), call.getString("kind2", ""), call.getFloat("volume2", NoiseService.volume2));
        call.resolve(state());
    }

    // A one-time nap alarm, a set number of minutes from now; it's removed once it's done
    @PluginMethod
    public void nap(PluginCall call) {
        int mins = Math.max(1, call.getInt("minutes", 20));
        JSObject a = call.getObject("alarm");
        try {
            JSONObject o = a != null ? new JSONObject(a.toString()) : new JSONObject();
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.add(java.util.Calendar.MINUTE, mins);
            o.put("id", "nap");
            o.put("nap", true);
            o.put("h", cal.get(java.util.Calendar.HOUR_OF_DAY));
            o.put("m", cal.get(java.util.Calendar.MINUTE));
            o.put("days", new JSONArray());
            o.put("on", true);
            o.put("label", "Nap");
            o.put("lastFired", 0);
            o.put("snoozes", 0);
            o.put("snoozeUntil", cal.getTimeInMillis());   // rings at exactly now + minutes
            if (AlarmStore.paused(getContext())) AlarmStore.setPaused(getContext(), false);
            AlarmStore.upsert(getContext(), o);
            Scheduler.schedule(getContext());
        } catch (Exception e) { call.reject("Couldn't set the nap"); return; }
        call.resolve(state());
    }

    @PluginMethod
    public void calmVolume(PluginCall call) {
        NoiseService.volume = NoiseService.clamp(call.getFloat("volume", NoiseService.volume));
        call.resolve();
    }

    @PluginMethod
    public void preview(PluginCall call) {
        Intent i = new Intent(getContext(), RingService.class).setAction(RingService.ACTION_PREVIEW).putExtra("sound", call.getString("sound", "bowl"));
        try {
            if (Build.VERSION.SDK_INT >= 26) getContext().startForegroundService(i); else getContext().startService(i);
        } catch (Exception e) { call.reject("Couldn't play"); return; }
        call.resolve();
    }

    @PluginMethod
    public void stopPreview(PluginCall call) {
        try { getContext().startService(new Intent(getContext(), RingService.class).setAction(RingService.ACTION_STOP_PREVIEW)); } catch (Exception ignored) {}
        call.resolve();
    }

    // ---- what Android needs allowed ----
    @PluginMethod
    public void allow(PluginCall call) {
        String what = call.getString("what", "");
        Context c = getContext();
        String pkg = c.getPackageName();
        Intent i = null;
        switch (what) {
            case "notifications":
                if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        && !getContext().getSharedPreferences("dawn", 0).getBoolean("askedNotes", false)) {
                    getContext().getSharedPreferences("dawn", 0).edit().putBoolean("askedNotes", true).apply();
                    getActivity().requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, 77);
                    call.resolve();
                    return;
                }
                i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg);
                break;
            case "fullScreen":
                if (Build.VERSION.SDK_INT >= 34) i = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + pkg));
                break;
            case "exact":
                if (Build.VERSION.SDK_INT >= 31) i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + pkg));
                break;
            case "battery":
                i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + pkg));
                break;
            case "sound":
                i = new Intent(Settings.ACTION_SOUND_SETTINGS);
                break;
            default:
                i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
        }
        if (i != null) {
            try { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); }
            catch (Exception e) {
                try { c.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
            }
        }
        call.resolve();
    }

    // the page asks for a fresh state when it comes back to the front; the native side also pushes changes
    @Override
    protected void handleOnResume() {
        super.handleOnResume();
        notifyListeners("changed", state());
    }
}
