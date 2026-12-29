package io.github.jwillhub.messages;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The Deleted folder. A deleted text or chat isn't erased right away: it's hidden here, can be put back, and is
 * erased from the phone for good after DAYS days (or when "Delete forever" is tapped).
 */
final class Trash {
    static final int DAYS = 30;
    static final long KEEP = DAYS * 24L * 60 * 60 * 1000;

    /** one thing in the Deleted folder: a single text, or a whole chat (every text up to cut) */
    static final class Item {
        boolean chat; long thread, at, cut, date; String key, who, words; int count;
        long left() { return Math.max(0, at + KEEP - System.currentTimeMillis()); }
        JSONObject json() throws Exception {
            JSONObject o = new JSONObject();
            o.put("chat", chat); o.put("th", thread); o.put("at", at); o.put("cut", cut); o.put("date", date);
            o.put("k", key == null ? "" : key); o.put("who", who == null ? "" : who); o.put("w", words == null ? "" : words); o.put("n", count);
            return o;
        }
        static Item of(JSONObject o) {
            Item i = new Item();
            i.chat = o.optBoolean("chat"); i.thread = o.optLong("th"); i.at = o.optLong("at"); i.cut = o.optLong("cut");
            i.date = o.optLong("date"); i.key = o.optString("k"); i.who = o.optString("who"); i.words = o.optString("w"); i.count = o.optInt("n");
            return i;
        }
    }

    private static final Object LOCK = new Object();
    private static List<Item> cache;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("trash", Context.MODE_PRIVATE); }

    static List<Item> items(Context c) {
        synchronized (LOCK) {
            if (cache == null) {
                cache = new ArrayList<>();
                try {
                    JSONArray a = new JSONArray(prefs(c).getString("items", "[]"));
                    for (int i = 0; i < a.length(); i++) cache.add(Item.of(a.getJSONObject(i)));
                } catch (Exception ignored) { }
            }
            return new ArrayList<>(cache);
        }
    }

    private static void save(Context c, List<Item> list) {
        synchronized (LOCK) {
            cache = new ArrayList<>(list);
            JSONArray a = new JSONArray();
            for (Item i : list) try { a.put(i.json()); } catch (Exception ignored) { }
            prefs(c).edit().putString("items", a.toString()).apply();
        }
        poke(c);
    }

    /** makes open screens reload */
    private static void poke(Context c) {
        try { c.getContentResolver().notifyChange(Uri.parse("content://mms-sms/"), null); } catch (Exception ignored) { }
    }

    static int count(Context c) { return items(c).size(); }

    /** true when this text sits in the Deleted folder, on its own or as part of a deleted chat */
    static boolean hides(Context c, long thread, Data.Msg m) {
        for (Item i : items(c)) {
            if (i.chat) { if (i.thread == thread && m.date <= i.cut) return true; }
            else if (m.key().equals(i.key)) return true;
        }
        return false;
    }

    static boolean touches(Context c, long thread) {
        for (Item i : items(c)) if (i.thread == thread) return true;
        return false;
    }

    static void addTexts(Context c, long thread, String who, List<Data.Msg> msgs) {
        List<Item> list = items(c);
        long now = System.currentTimeMillis();
        for (Data.Msg m : msgs) {
            if (m.id <= 0) continue;
            Item i = new Item();
            i.thread = thread; i.at = now; i.key = m.key(); i.date = m.date;
            i.who = m.dir == Data.OUT ? "You to " + who : (m.from != null && who != null && who.contains(",") ? Data.name(c, m.from) : who);
            i.words = Data.preview(m);
            list.add(i);
            markRead(c, m);
        }
        save(c, list);
    }

    /** puts the whole chat in the folder: every text in it right now */
    static void addChat(Context c, long thread) {
        List<Data.Msg> all = Data.messagesAll(c, thread, 5000);
        if (all.isEmpty()) return;
        Item i = new Item();
        i.chat = true; i.thread = thread; i.at = System.currentTimeMillis();
        Data.Msg last = all.get(all.size() - 1);
        i.cut = last.date; i.date = last.date; i.count = all.size();
        i.who = Data.title(c, Data.threadAddresses(c, thread));
        i.words = Data.preview(last);
        List<Item> list = items(c);
        list.add(i);
        Data.markRead(c, thread);
        save(c, list);
    }

    static void restore(Context c, Item it) {
        List<Item> list = items(c);
        for (int k = list.size() - 1; k >= 0; k--) if (same(list.get(k), it)) list.remove(k);
        save(c, list);
    }

    static void restoreAll(Context c) { save(c, new ArrayList<>()); }

    /** erases it from the phone for good */
    static void forever(Context c, Item it) {
        erase(c, it);
        List<Item> list = items(c);
        for (int k = list.size() - 1; k >= 0; k--) {
            Item o = list.get(k);
            if (same(o, it) || (it.chat && !o.chat && o.thread == it.thread && o.date <= it.cut)) list.remove(k);
        }
        save(c, list);
    }

    static void emptyAll(Context c) {
        for (Item i : items(c)) erase(c, i);
        save(c, new ArrayList<>());
    }

    /** erases whatever has been in the folder longer than DAYS days */
    static void purge(Context c) {
        List<Item> list = items(c), keep = new ArrayList<>();
        boolean changed = false;
        for (Item i : list) {
            if (i.left() <= 0) { erase(c, i); changed = true; } else keep.add(i);
        }
        if (changed) save(c, keep);
    }

    private static boolean same(Item a, Item b) {
        return a.chat == b.chat && a.thread == b.thread && a.at == b.at && String.valueOf(a.key).equals(String.valueOf(b.key));
    }

    private static void erase(Context c, Item i) {
        try {
            if (i.chat) {
                c.getContentResolver().delete(Data.SMS, "thread_id=" + i.thread + " AND date<=" + i.cut, null);
                c.getContentResolver().delete(Data.MMS, "thread_id=" + i.thread + " AND date<=" + (i.cut / 1000L), null);
            } else if (i.key != null && i.key.length() > 1) {
                Uri u = Uri.withAppendedPath(i.key.startsWith("m") ? Data.MMS : Data.SMS, i.key.substring(1));
                c.getContentResolver().delete(u, null, null);
            }
        } catch (Exception ignored) { }
    }

    private static void markRead(Context c, Data.Msg m) {
        try {
            ContentValues v = new ContentValues();
            v.put("read", 1); v.put("seen", 1);
            c.getContentResolver().update(m.uri(), v, null, null);
        } catch (Exception ignored) { }
    }
}
