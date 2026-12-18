package io.github.jwillhub.dawn;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

// All alarms and settings live here (on the phone, in the app's private storage), so the alarm screen,
// the widget and the restart-after-reboot code all read the same list the app shows.
public final class AlarmStore {
    private AlarmStore() {}

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("dawn", Context.MODE_PRIVATE);
    }

    static synchronized JSONArray alarms(Context c) {
        try { return new JSONArray(prefs(c).getString("alarms", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    static synchronized void saveAll(Context c, JSONArray list) {
        prefs(c).edit().putString("alarms", list.toString()).commit();
    }

    static synchronized JSONObject settings(Context c) {
        try { return new JSONObject(prefs(c).getString("settings", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    static synchronized void saveSettings(Context c, JSONObject s) {
        prefs(c).edit().putString("settings", s.toString()).commit();
    }

    static boolean paused(Context c) { return settings(c).optBoolean("paused", false); }
    static boolean use24(Context c) { return settings(c).optBoolean("s24", false); }

    static synchronized void setPaused(Context c, boolean p) {
        JSONObject s = settings(c);
        try { s.put("paused", p); } catch (Exception ignored) {}
        saveSettings(c, s);
        if (p) {   // pausing also clears any snooze, so nothing rings until they turn alarms back on
            JSONArray a = alarms(c);
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) try { o.put("snoozeUntil", 0); } catch (Exception ignored) {} }
            saveAll(c, a);
        }
    }

    static synchronized JSONObject find(Context c, String id) {
        JSONArray a = alarms(c);
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && id.equals(o.optString("id"))) return o; }
        return null;
    }

    static synchronized void upsert(Context c, JSONObject alarm) {
        JSONArray a = alarms(c), out = new JSONArray();
        boolean found = false;
        String id = alarm.optString("id");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (id.equals(o.optString("id"))) { out.put(alarm); found = true; } else out.put(o);
        }
        if (!found) out.put(alarm);
        saveAll(c, out);
    }

    static synchronized void remove(Context c, String id) {
        JSONArray a = alarms(c), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null && !id.equals(o.optString("id"))) out.put(o); }
        saveAll(c, out);
    }

    static boolean hasDay(JSONObject a, int dow0) {   // dow0: 0 = Sunday ... 6 = Saturday
        JSONArray d = a.optJSONArray("days");
        if (d == null || d.length() == 0) return true;
        for (int i = 0; i < d.length(); i++) if (d.optInt(i, -1) == dow0) return true;
        return false;
    }

    static boolean repeats(JSONObject a) {
        JSONArray d = a.optJSONArray("days");
        return d != null && d.length() > 0;
    }

    // When this alarm rings next, or 0 if it won't. A snooze wins; otherwise the next matching day after `now`
    // (and after the last time it rang, so an alarm never rings twice for the same minute).
    static long nextFire(JSONObject a, long now) {
        if (!a.optBoolean("on", false)) return 0;
        long snz = a.optLong("snoozeUntil", 0);
        if (snz > now) return snz;
        long after = Math.max(now, a.optLong("lastFired", 0));
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.set(Calendar.HOUR_OF_DAY, a.optInt("h", 7));
        cal.set(Calendar.MINUTE, a.optInt("m", 0));
        for (int i = 0; i < 9; i++) {
            long t = cal.getTimeInMillis();
            if (t > after && hasDay(a, cal.get(Calendar.DAY_OF_WEEK) - 1) && t != a.optLong("skip", 0)) return t;
            cal.add(Calendar.DAY_OF_MONTH, 1);
            cal.set(Calendar.HOUR_OF_DAY, a.optInt("h", 7));
            cal.set(Calendar.MINUTE, a.optInt("m", 0));
        }
        return 0;
    }

    static final class Next { long time; List<JSONObject> alarms = new ArrayList<>(); }

    // The soonest alarm (with any others set for the very same minute, so they ring together)
    static Next next(Context c, long now) {
        Next n = new Next();
        if (paused(c)) return n;
        JSONArray a = alarms(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            long t = nextFire(o, now);
            if (t <= 0) continue;
            if (n.time == 0 || t < n.time) { n.time = t; n.alarms.clear(); n.alarms.add(o); }
            else if (t == n.time) n.alarms.add(o);
        }
        return n;
    }

    // The alarm rang: remember the minute so it isn't rung again, and clear the snooze it came from.
    static synchronized void markFired(Context c, List<String> ids, long when) {
        JSONArray a = alarms(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || !ids.contains(o.optString("id"))) continue;
            try {
                o.put("lastFired", when);
                o.put("snoozeUntil", 0);
                o.put("skip", 0);
            } catch (Exception ignored) {}
        }
        saveAll(c, a);
    }

    static synchronized void snooze(Context c, List<String> ids, long until) {
        JSONArray a = alarms(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || !ids.contains(o.optString("id"))) continue;
            try { o.put("snoozeUntil", until); o.put("on", true); o.put("snoozes", o.optInt("snoozes", 0) + 1); } catch (Exception ignored) {}
        }
        saveAll(c, a);
    }

    // Done for this time: one-time alarms switch off, repeating ones wait for their next day.
    static synchronized void dismiss(Context c, List<String> ids) {
        JSONArray a = alarms(c), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (!ids.contains(o.optString("id"))) { out.put(o); continue; }
            if (o.optBoolean("test", false) || o.optBoolean("nap", false)) continue;   // a test alarm or a nap is gone once it's done
            out.put(o);
            try {
                o.put("snoozeUntil", 0);
                o.put("snoozes", 0);
                if (!repeats(o)) o.put("on", false);
            } catch (Exception ignored) {}
        }
        saveAll(c, out);
    }

    static String fmtTime(Context c, long t) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(t);
        return fmtHM(c, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true);
    }

    static String fmtHM(Context c, int h, int m, boolean withAmPm) {
        if (use24(c)) return String.format(java.util.Locale.US, "%02d:%02d", h, m);
        String s = (h % 12 == 0 ? 12 : h % 12) + ":" + String.format(java.util.Locale.US, "%02d", m);
        return withAmPm ? s + (h < 12 ? " AM" : " PM") : s;
    }

    static String amPm(Context c, int h) { return use24(c) ? "" : (h < 12 ? "AM" : "PM"); }

    // "Today", "Tomorrow" or the weekday name
    static String dayWord(long t) {
        Calendar now = Calendar.getInstance(), d = Calendar.getInstance();
        d.setTimeInMillis(t);
        if (now.get(Calendar.YEAR) == d.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR)) return "Today";
        now.add(Calendar.DAY_OF_YEAR, 1);
        if (now.get(Calendar.YEAR) == d.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR)) return "Tomorrow";
        return new java.text.SimpleDateFormat("EEEE", java.util.Locale.US).format(new java.util.Date(t));
    }
}
