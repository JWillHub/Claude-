package io.github.jwillhub.ledger;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Events;
import android.provider.CalendarContract.Instances;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.util.TimeZone;

// LedgerCal reads and writes the phone's own calendar. The Outlook app keeps a copy of Outlook there
// (when its "Sync calendars" setting is on) and carries changes made here back to Outlook.
@CapacitorPlugin(
    name = "LedgerCal",
    permissions = { @Permission(alias = "calendar", strings = { Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR }) }
)
public class LedgerCalPlugin extends Plugin {

    private boolean granted() { return getPermissionState("calendar") == PermissionState.GRANTED; }
    private ContentResolver cr() { return getContext().getContentResolver(); }
    // Large numbers such as times arrive as Long, which PluginCall.getDouble does not read, so take any number as it comes
    private long num(PluginCall call, String key) {
        Object v = call.getData().opt(key);
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) { try { return Long.parseLong((String) v); } catch (NumberFormatException ignored) {} }
        return Long.MIN_VALUE;
    }
    private boolean bad(long... xs) { for (long x : xs) if (x == Long.MIN_VALUE) return true; return false; }

    @PluginMethod
    public void check(PluginCall call) {
        JSObject r = new JSObject();
        r.put("granted", granted());
        call.resolve(r);
    }

    @PluginMethod
    public void request(PluginCall call) {
        if (granted()) { check(call); return; }
        requestPermissionForAlias("calendar", call, "calendarAnswered");
    }

    @PermissionCallback
    private void calendarAnswered(PluginCall call) { check(call); }

    // every calendar on the phone, and whether Ledger may add to it
    @PluginMethod
    public void calendars(PluginCall call) {
        if (!granted()) { call.reject("No calendar access"); return; }
        String[] p = { Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE, Calendars.CALENDAR_COLOR, Calendars.CALENDAR_ACCESS_LEVEL, Calendars.VISIBLE, Calendars.OWNER_ACCOUNT, Calendars.IS_PRIMARY };
        JSArray list = new JSArray();
        try (Cursor c = cr().query(Calendars.CONTENT_URI, p, null, null, null)) {
            while (c != null && c.moveToNext()) {
                JSObject o = new JSObject();
                o.put("id", c.getLong(0));
                o.put("name", c.getString(1));
                o.put("account", c.getString(2));
                o.put("type", c.getString(3));
                o.put("color", String.format("#%06X", 0xFFFFFF & c.getInt(4)));
                o.put("writable", c.getInt(5) >= Calendars.CAL_ACCESS_CONTRIBUTOR);
                o.put("visible", c.isNull(6) || c.getInt(6) == 1);
                o.put("owner", c.isNull(7) ? "" : c.getString(7));
                o.put("primary", !c.isNull(8) && c.getInt(8) == 1);
                list.put(o);
            }
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); return; }
        JSObject r = new JSObject();
        r.put("calendars", list);
        call.resolve(r);
    }

    // the events of one calendar between two times, with repeating events split into their days
    @PluginMethod
    public void day(PluginCall call) {
        if (!granted()) { call.reject("No calendar access"); return; }
        long cal = num(call, "cal"), from = num(call, "from"), to = num(call, "to");
        if (bad(cal, from, to)) { call.reject("Ledger sent the calendar a time it could not read"); return; }
        Uri.Builder b = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, from);
        ContentUris.appendId(b, to);
        String[] p = { Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.TITLE, Instances.ALL_DAY, Instances.RRULE, Instances.ORIGINAL_ID, Instances.STATUS, Instances.EVENT_COLOR };
        JSArray list = new JSArray();
        try (Cursor c = cr().query(b.build(), p, Instances.CALENDAR_ID + "=?", new String[] { String.valueOf(cal) }, Instances.BEGIN)) {
            while (c != null && c.moveToNext()) {
                JSObject o = new JSObject();
                o.put("id", c.getLong(0));
                o.put("begin", c.getLong(1));
                o.put("end", c.getLong(2));
                o.put("title", c.isNull(3) ? "" : c.getString(3));
                o.put("allDay", c.getInt(4) == 1);
                o.put("recurring", !c.isNull(5) && c.getString(5).length() > 0);
                if (!c.isNull(6)) o.put("orig", c.getLong(6));
                o.put("canceled", !c.isNull(7) && c.getInt(7) == Events.STATUS_CANCELED);
                // the event's own color, such as an Outlook category; empty when it only has the calendar's color
                if (!c.isNull(8)) o.put("color", String.format("#%06X", 0xFFFFFF & c.getInt(8)));
                list.put(o);
            }
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); return; }
        JSObject r = new JSObject();
        r.put("events", list);
        r.put("from", from);
        r.put("to", to);
        call.resolve(r);
    }

    private ContentValues values(PluginCall call) {
        ContentValues v = new ContentValues();
        long begin = num(call, "begin"), end = num(call, "end");
        if (bad(begin, end) || end < begin) throw new IllegalArgumentException("Ledger sent the calendar a time it could not read");
        String rrule = call.getString("rrule");
        v.put(Events.DTSTART, begin);
        v.put(Events.TITLE, call.getString("title", ""));
        v.put(Events.EVENT_TIMEZONE, TimeZone.getDefault().getID());
        if (rrule != null && rrule.length() > 0) {
            // a repeating event has a length instead of an end time
            v.put(Events.RRULE, rrule);
            v.put(Events.DURATION, "PT" + Math.max(1, (end - begin) / 60000) + "M");
            v.putNull(Events.DTEND);
        } else {
            v.put(Events.DTEND, end);
        }
        return v;
    }

    @PluginMethod
    public void insert(PluginCall call) {
        if (!granted()) { call.reject("No calendar access"); return; }
        try {
            ContentValues v = values(call);
            v.put(Events.CALENDAR_ID, num(call, "cal"));
            if (bad(num(call, "cal"))) { call.reject("No calendar picked"); return; }
            Uri u = cr().insert(Events.CONTENT_URI, v);
            if (u == null) { call.reject("The calendar did not take the event"); return; }
            JSObject r = new JSObject();
            r.put("id", ContentUris.parseId(u));
            r.put("begin", num(call, "begin"));
            call.resolve(r);
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); }
    }

    @PluginMethod
    public void update(PluginCall call) {
        if (!granted()) { call.reject("No calendar access"); return; }
        try {
            ContentValues v = values(call);
            if (call.getString("rrule") == null) { v.putNull(Events.RRULE); v.putNull(Events.DURATION); }
            cr().update(ContentUris.withAppendedId(Events.CONTENT_URI, num(call, "id")), v, null, null);
            call.resolve();
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); }
    }

    @PluginMethod
    public void remove(PluginCall call) {
        if (!granted()) { call.reject("No calendar access"); return; }
        try {
            cr().delete(ContentUris.withAppendedId(Events.CONTENT_URI, num(call, "id")), null, null);
            call.resolve();
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); }
    }

    // change or cancel one day of a repeating event, leaving the rest of the series as it is
    @PluginMethod
    public void exception(PluginCall call) {
        if (!granted()) { call.reject("No calendar access"); return; }
        try {
            if (bad(num(call, "id"), num(call, "original"))) { call.reject("Ledger sent the calendar a time it could not read"); return; }
            ContentValues v = new ContentValues();
            v.put(Events.ORIGINAL_INSTANCE_TIME, num(call, "original"));
            if (Boolean.TRUE.equals(call.getBoolean("cancel", false))) {
                v.put(Events.STATUS, Events.STATUS_CANCELED);
            } else {
                v.put(Events.DTSTART, num(call, "begin"));
                v.put(Events.DTEND, num(call, "end"));
                v.put(Events.TITLE, call.getString("title", ""));
                v.put(Events.EVENT_TIMEZONE, TimeZone.getDefault().getID());
            }
            Uri u = cr().insert(ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, num(call, "id")), v);
            JSObject r = new JSObject();
            r.put("id", u == null ? -1L : ContentUris.parseId(u));
            call.resolve(r);
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); }
    }

    // how many timed events each calendar has between two times, to show which one holds your events
    @PluginMethod
    public void counts(PluginCall call) {
        if (!granted()) { call.reject("No calendar access"); return; }
        long from = num(call, "from"), to = num(call, "to");
        if (bad(from, to)) { call.reject("Ledger sent the calendar a time it could not read"); return; }
        Uri.Builder b = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, from);
        ContentUris.appendId(b, to);
        JSObject r = new JSObject();
        try (Cursor c = cr().query(b.build(), new String[] { Instances.CALENDAR_ID, Instances.ALL_DAY }, null, null, null)) {
            while (c != null && c.moveToNext()) {
                if (c.getInt(1) == 1) continue;
                String k = String.valueOf(c.getLong(0));
                r.put(k, r.optInt(k, 0) + 1);
            }
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); return; }
        call.resolve(r);
    }

    // An earlier Ledger build saved its events at the very start of 1970 because of the number problem above.
    // Find those in one calendar, delete them, and say what they were called.
    @PluginMethod
    public void cleanup(PluginCall call) {
        if (!granted()) { call.reject("No calendar access"); return; }
        long cal = num(call, "cal");
        if (bad(cal)) { call.reject("No calendar picked"); return; }
        JSArray titles = new JSArray();
        int removed = 0;
        String where = Events.CALENDAR_ID + "=? AND " + Events.DELETED + "=0 AND " + Events.DTSTART + "<? AND " + Events.DTSTART + ">?";
        String[] args = { String.valueOf(cal), "86400000", "-86400000" };
        try (Cursor c = cr().query(Events.CONTENT_URI, new String[] { Events._ID, Events.TITLE, Events.RRULE, Events.ORIGINAL_ID }, where, args, null)) {
            while (c != null && c.moveToNext()) {
                boolean series = !c.isNull(2) && c.getString(2).length() > 0;
                if (c.isNull(3)) {
                    JSObject t = new JSObject();
                    t.put("title", c.isNull(1) ? "" : c.getString(1));
                    t.put("weekly", series);
                    titles.put(t);
                }
                cr().delete(ContentUris.withAppendedId(Events.CONTENT_URI, c.getLong(0)), null, null);
                removed++;
            }
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); return; }
        JSObject r = new JSObject();
        r.put("removed", removed);
        r.put("titles", titles);
        call.resolve(r);
    }

    // whether an event is still in the calendar
    @PluginMethod
    public void exists(PluginCall call) {
        if (!granted()) { call.reject("No calendar access"); return; }
        boolean found = false;
        try (Cursor c = cr().query(Events.CONTENT_URI, new String[] { Events._ID }, Events._ID + "=? AND " + Events.DELETED + "=0", new String[] { String.valueOf(num(call, "id")) }, null)) {
            found = c != null && c.moveToFirst();
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); return; }
        JSObject r = new JSObject();
        r.put("found", found);
        call.resolve(r);
    }
}
