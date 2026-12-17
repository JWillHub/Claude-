package io.github.jwillhub.dawn;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import java.util.Calendar;

// Home screen widget: the next alarm in large type, its day and name, and an On / Paused switch for all alarms.
// Tapping anywhere else opens the app.
public class DawnWidget extends AppWidgetProvider {
    static final String ACTION_TOGGLE = "io.github.jwillhub.dawn.WIDGET_TOGGLE";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { draw(c); }

    @Override
    public void onReceive(Context c, Intent i) {
        if (ACTION_TOGGLE.equals(i.getAction())) {
            AlarmStore.setPaused(c, !AlarmStore.paused(c));
            Scheduler.schedule(c);   // redraws the widget too
            return;
        }
        super.onReceive(c, i);
    }

    static void refresh(Context c) {
        try { draw(c.getApplicationContext()); } catch (Throwable ignored) {}
    }

    static void draw(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, DawnWidget.class));
        if (ids == null || ids.length == 0) return;
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.dawn_widget);
        boolean paused = AlarmStore.paused(c);
        long now = System.currentTimeMillis();
        AlarmStore.Next n = AlarmStore.next(c, now);
        long t = n.time;
        String label = n.alarms.isEmpty() ? "" : n.alarms.get(0).optString("label", "").trim();
        if (paused) {
            // show what would ring if they turned alarms back on
            org.json.JSONArray all = AlarmStore.alarms(c);
            for (int i = 0; i < all.length(); i++) {
                org.json.JSONObject o = all.optJSONObject(i);
                long x = o == null ? 0 : AlarmStore.nextFire(o, now);
                if (x > 0 && (t == 0 || x < t)) { t = x; label = o.optString("label", "").trim(); }
            }
        }
        if (t == 0) {
            v.setTextViewText(R.id.dw_time, "--:--");
            v.setTextViewText(R.id.dw_ampm, "");
            v.setTextViewText(R.id.dw_sub, paused ? "Alarms paused" : "No alarms on");
        } else {
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(t);
            int hh = cal.get(Calendar.HOUR_OF_DAY), mm = cal.get(Calendar.MINUTE);
            v.setTextViewText(R.id.dw_time, AlarmStore.fmtHM(c, hh, mm, false));
            v.setTextViewText(R.id.dw_ampm, AlarmStore.amPm(c, hh));
            String sub = AlarmStore.dayWord(t) + (label.isEmpty() ? "" : "  \u00B7  " + label);
            v.setTextViewText(R.id.dw_sub, paused ? "Paused  \u00B7  " + sub : sub);
        }
        v.setTextColor(R.id.dw_time, paused ? 0x66FFFFFF : 0xFFFFFFFF);
        v.setTextColor(R.id.dw_ampm, paused ? 0x40FFFFFF : 0x99FFFFFF);
        v.setTextViewText(R.id.dw_toggle, paused ? "Off" : "On");
        v.setTextColor(R.id.dw_toggle, paused ? 0xB3FFFFFF : 0xFF000000);
        v.setInt(R.id.dw_toggle, "setBackgroundResource", paused ? R.drawable.dawn_pill_off : R.drawable.dawn_pill_on);

        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        v.setOnClickPendingIntent(R.id.dw_root, PendingIntent.getActivity(c, 30, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        Intent toggle = new Intent(c, DawnWidget.class).setAction(ACTION_TOGGLE);
        v.setOnClickPendingIntent(R.id.dw_toggle, PendingIntent.getBroadcast(c, 31, toggle, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        m.updateAppWidget(ids, v);
    }
}
