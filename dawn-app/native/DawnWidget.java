package io.github.jwillhub.dawn;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

// Home screen widget: the next alarm in large type, its day and name, and an on/off switch for all alarms.
// Stretched taller (Android 12 and later), it lists every alarm with its own switch. Tapping the top opens the app.
public class DawnWidget extends AppWidgetProvider {
    static final String ACTION_TOGGLE = "io.github.jwillhub.dawn.WIDGET_TOGGLE";
    static final String ACTION_ROW = "io.github.jwillhub.dawn.WIDGET_ROW";
    static final int LIST_MIN_DP = 140;   // tall enough for the list below the header

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { draw(c); }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) { draw(c); }

    @Override
    public void onReceive(Context c, Intent i) {
        if (ACTION_TOGGLE.equals(i.getAction())) {
            AlarmStore.setPaused(c, !AlarmStore.paused(c));
            Scheduler.schedule(c);   // redraws the widget too
            return;
        }
        if (ACTION_ROW.equals(i.getAction())) {
            String id = i.getStringExtra("id");
            JSONObject a = id == null ? null : AlarmStore.find(c, id);
            if (a != null) {
                try {
                    boolean on = !a.optBoolean("on", false);
                    a.put("on", on);
                    if (!on) a.put("snoozeUntil", 0);
                    else a.put("skip", 0);
                } catch (Exception ignored) {}
                AlarmStore.upsert(c, a);
                Scheduler.schedule(c);
            }
            return;
        }
        super.onReceive(c, i);
    }

    static void refresh(Context c) {
        try { draw(c.getApplicationContext()); } catch (Throwable ignored) {}
    }

    static String daysText(JSONObject a) {
        JSONArray d = a.optJSONArray("days");
        if (d == null || d.length() == 0) return "Once";
        boolean[] on = new boolean[7];
        for (int i = 0; i < d.length(); i++) { int x = d.optInt(i, -1); if (x >= 0 && x < 7) on[x] = true; }
        int n = 0; for (boolean b : on) if (b) n++;
        if (n == 7) return "Every day";
        if (n == 5 && !on[0] && !on[6]) return "Weekdays";
        if (n == 2 && on[0] && on[6]) return "Weekends";
        String[] names = { "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat" };
        StringBuilder sb = new StringBuilder();
        for (int k = 1; k <= 7; k++) { int i = k % 7; if (on[i]) { if (sb.length() > 0) sb.append(' '); sb.append(names[i]); } }
        return sb.toString();
    }

    static void draw(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, DawnWidget.class));
        if (ids == null || ids.length == 0) return;
        boolean paused = AlarmStore.paused(c);
        long now = System.currentTimeMillis();
        AlarmStore.Next n = AlarmStore.next(c, now);
        long t = n.time;
        String label = n.alarms.isEmpty() ? "" : n.alarms.get(0).optString("label", "").trim();
        JSONArray all = AlarmStore.alarms(c);
        if (paused) {
            // show what would ring if they turned alarms back on
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.optJSONObject(i);
                long x = o == null ? 0 : AlarmStore.nextFire(o, now);
                if (x > 0 && (t == 0 || x < t)) { t = x; label = o.optString("label", "").trim(); }
            }
        }
        // every alarm, by time of day, for the stretched list
        List<JSONObject> list = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o != null && !o.optBoolean("test", false) && !o.optBoolean("nap", false)) list.add(o);
        }
        Collections.sort(list, (x, y) -> (x.optInt("h") * 60 + x.optInt("m")) - (y.optInt("h") * 60 + y.optInt("m")));

        for (int id : ids) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.dawn_widget);
            if (t == 0) {
                v.setTextViewText(R.id.dw_time, "--:--");
                v.setTextViewText(R.id.dw_ampm, "");
                v.setTextViewText(R.id.dw_sub, paused ? "ALARMS PAUSED" : "NO ALARMS ON");
            } else {
                Calendar cal = Calendar.getInstance();
                cal.setTimeInMillis(t);
                int hh = cal.get(Calendar.HOUR_OF_DAY), mm = cal.get(Calendar.MINUTE);
                v.setTextViewText(R.id.dw_time, AlarmStore.fmtHM(c, hh, mm, false));
                v.setTextViewText(R.id.dw_ampm, AlarmStore.amPm(c, hh));
                String sub = (paused ? "PAUSED" : "NEXT") + "  \u00B7  " + AlarmStore.dayWord(t).toUpperCase();
                if (!label.isEmpty()) sub += "  \u00B7  " + label.toUpperCase();
                v.setTextViewText(R.id.dw_sub, sub);
            }
            v.setTextColor(R.id.dw_time, paused ? 0x66FFFFFF : 0xFFFFFFFF);
            v.setTextColor(R.id.dw_ampm, paused ? 0x40FFFFFF : 0x99FFFFFF);
            v.setImageViewResource(R.id.dw_toggle, paused ? R.drawable.dawn_sw_off : R.drawable.dawn_sw_on);

            Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent openPi = PendingIntent.getActivity(c, 30, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            v.setOnClickPendingIntent(R.id.dw_root, openPi);
            v.setOnClickPendingIntent(R.id.dw_head, openPi);
            Intent toggle = new Intent(c, DawnWidget.class).setAction(ACTION_TOGGLE);
            v.setOnClickPendingIntent(R.id.dw_toggle, PendingIntent.getBroadcast(c, 31, toggle, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

            Bundle opts = m.getAppWidgetOptions(id);
            int hDp = opts == null ? 0 : Math.max(opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0), opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0));
            boolean tall = hDp >= LIST_MIN_DP && !list.isEmpty() && Build.VERSION.SDK_INT >= 31;
            if (tall) {
                showList(c, v, list, paused);
                v.setViewVisibility(R.id.dw_div, View.VISIBLE);
                v.setViewVisibility(R.id.dw_list, View.VISIBLE);
            } else {
                v.setViewVisibility(R.id.dw_div, View.GONE);
                v.setViewVisibility(R.id.dw_list, View.GONE);
            }
            m.updateAppWidget(id, v);
        }
    }

    @android.annotation.TargetApi(31)
    static void showList(Context c, RemoteViews v, List<JSONObject> list, boolean paused) {
        RemoteViews.RemoteCollectionItems.Builder b = new RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1);
        for (JSONObject a : list) {
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.dawn_widget_row);
            int h = a.optInt("h"), mm = a.optInt("m");
            boolean on = a.optBoolean("on", false);
            r.setTextViewText(R.id.row_time, AlarmStore.fmtHM(c, h, mm, false));
            r.setTextViewText(R.id.row_ampm, AlarmStore.amPm(c, h));
            String lab = a.optString("label", "").trim();
            r.setTextViewText(R.id.row_sub, daysText(a) + (lab.isEmpty() ? "" : "  \u00B7  " + lab));
            boolean lit = on && !paused;
            r.setTextColor(R.id.row_time, lit ? 0xFFFFFFFF : 0x59FFFFFF);
            r.setTextColor(R.id.row_ampm, lit ? 0x80FFFFFF : 0x40FFFFFF);
            r.setTextColor(R.id.row_sub, lit ? 0x80FFFFFF : 0x40FFFFFF);
            r.setImageViewResource(R.id.row_sw, on ? R.drawable.dawn_sw_on : R.drawable.dawn_sw_off);
            r.setOnClickFillInIntent(R.id.row_sw, new Intent().putExtra("id", a.optString("id")));
            b.addItem(a.optString("id").hashCode(), r);
        }
        v.setRemoteAdapter(R.id.dw_list, b.build());
        Intent row = new Intent(c, DawnWidget.class).setAction(ACTION_ROW);
        v.setPendingIntentTemplate(R.id.dw_list, PendingIntent.getBroadcast(c, 32, row, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE));
    }
}
