package io.github.jwillhub.messages;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.Telephony;
import android.telephony.PhoneNumberUtils;
import android.text.TextUtils;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Reads and writes the phone's shared text message store (the same one every texting app uses). */
final class Data {
    static final Uri CONVOS = Uri.parse("content://mms-sms/conversations?simple=true");
    static final Uri ADDRS = Uri.parse("content://mms-sms/canonical-addresses");
    static final Uri SMS = Uri.parse("content://sms"), MMS = Uri.parse("content://mms"), PART = Uri.parse("content://mms/part");

    static final class Convo {
        long thread, date; String snippet; List<String> addresses = new ArrayList<>(); int unread; boolean attachment, error;
        String title(Context c) { return Data.title(c, addresses); }
        boolean group() { return addresses.size() > 1; }
    }

    static final int IN = 1, OUT = 2;
    static final int ST_NONE = 0, ST_SENDING = 1, ST_SENT = 2, ST_FAILED = 3, ST_DELIVERED = 4, ST_WAITING = 5;

    static final class Msg {
        long id, date; boolean mms; int dir, status; String body, from, subject; List<Uri> pictures = new ArrayList<>();
        List<String[]> files = new ArrayList<>(); // {uri, content type, label}
        boolean notDownloaded;
        String key() { return (mms ? "m" : "s") + id; }
        Uri uri() { return Uri.withAppendedPath(mms ? MMS : SMS, String.valueOf(id)); }
    }

    // ---------- people ----------

    private static final Map<String, String> NAMES = new HashMap<>();
    static void forgetNames() { synchronized (NAMES) { NAMES.clear(); } }

    static String name(Context c, String address) {
        if (TextUtils.isEmpty(address)) return "Unknown";
        synchronized (NAMES) { if (NAMES.containsKey(address)) return NAMES.get(address); }
        String found = null;
        try (Cursor q = c.getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address)),
                new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst()) found = q.getString(0);
        } catch (Exception ignored) { }
        String n = found != null ? found : pretty(address);
        synchronized (NAMES) { NAMES.put(address, n); }
        return n;
    }

    static boolean known(Context c, String address) { return !name(c, address).equals(pretty(address)); }

    static String pretty(String address) {
        if (address == null) return "";
        if (address.contains("@") || address.matches(".*[A-Za-z].*")) return address;
        String f = PhoneNumberUtils.formatNumber(address, Locale.getDefault().getCountry().isEmpty() ? "US" : Locale.getDefault().getCountry());
        return f != null ? f : address;
    }

    static String title(Context c, List<String> addresses) {
        if (addresses.isEmpty()) return "Unknown";
        if (addresses.size() == 1) return name(c, addresses.get(0));
        List<String> firsts = new ArrayList<>();
        for (String a : addresses) {
            String n = name(c, a);
            firsts.add(known(c, a) ? n.split(" ")[0] : n);
        }
        if (firsts.size() <= 3) return TextUtils.join(", ", firsts);
        return firsts.get(0) + ", " + firsts.get(1) + " + " + (firsts.size() - 2);
    }

    // ---------- conversations ----------

    static Map<Long, String> canonical(ContentResolver r) {
        Map<Long, String> m = new HashMap<>();
        try (Cursor q = r.query(ADDRS, new String[]{"_id", "address"}, null, null, null)) {
            while (q != null && q.moveToNext()) m.put(q.getLong(0), q.getString(1));
        } catch (Exception ignored) { }
        return m;
    }

    static List<Convo> convos(Context c) {
        ContentResolver r = c.getContentResolver();
        List<Convo> out = new ArrayList<>();
        Map<Long, String> addr = canonical(r);
        Map<Long, Integer> unread = unreadCounts(r);
        try (Cursor q = r.query(CONVOS, new String[]{"_id", "date", "snippet", "recipient_ids", "has_attachment", "error", "message_count"}, null, null, "date DESC")) {
            while (q != null && q.moveToNext()) {
                if (q.getInt(6) == 0) continue;
                Convo v = new Convo();
                v.thread = q.getLong(0); v.date = q.getLong(1); v.snippet = q.getString(2);
                v.attachment = q.getInt(4) != 0; v.error = q.getInt(5) != 0;
                v.addresses = withoutMe(c, addressesFor(q.getString(3), addr));
                Integer u = unread.get(v.thread); v.unread = u == null ? 0 : u;
                if (Trash.touches(c, v.thread)) {
                    // some of this chat is in the Deleted folder: show what's left, or leave the chat out
                    List<Msg> left = messages(c, v.thread, 40);
                    if (left.isEmpty()) continue;
                    Msg last = left.get(left.size() - 1);
                    v.snippet = preview(last); v.date = last.date;
                }
                out.add(v);
            }
        } catch (Exception ignored) { }
        out.sort((a, b) -> Long.compare(b.date, a.date));
        return out;
    }

    // ---------- my own numbers ----------

    private static volatile List<String> mine;

    /** this phone's own numbers, so a group chat never lists (or texts) you as one of its people */
    static List<String> myNumbers(Context c) {
        List<String> got = mine;
        if (got != null) return got;
        List<String> out = new ArrayList<>();
        try {
            android.telephony.SubscriptionManager sm = c.getSystemService(android.telephony.SubscriptionManager.class);
            List<android.telephony.SubscriptionInfo> subs = sm == null ? null : sm.getActiveSubscriptionInfoList();
            if (subs != null) for (android.telephony.SubscriptionInfo si : subs) {
                try { if (android.os.Build.VERSION.SDK_INT >= 33) addNum(out, sm.getPhoneNumber(si.getSubscriptionId())); } catch (Exception ignored) { }
                try { addNum(out, si.getNumber()); } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        try { addNum(out, c.getSystemService(android.telephony.TelephonyManager.class).getLine1Number()); } catch (Exception ignored) { }
        if (out.isEmpty()) addNum(out, Prefs.get(c).getString("my_number_learned", null));
        if (!out.isEmpty()) mine = out;
        return out;
    }

    /** remembers this phone's number when the phone itself won't tell us */
    static void learnMyNumber(Context c, String n) {
        if (n == null || n.replaceAll("[^0-9]", "").length() < 7 || !myNumbers(c).isEmpty()) return;
        Prefs.get(c).edit().putString("my_number_learned", n).apply();
        mine = null;
    }

    private static void addNum(List<String> out, String n) {
        if (n == null || n.replaceAll("[^0-9]", "").length() < 7) return;
        for (String o : out) if (android.telephony.PhoneNumberUtils.compare(o, n)) return;
        out.add(n);
    }

    static boolean isMe(Context c, String address) {
        if (address == null) return false;
        for (String n : myNumbers(c)) if (android.telephony.PhoneNumberUtils.compare(n, address)) return true;
        return false;
    }

    /** leaves my own number out of a list of people (unless I'm the only one in it) */
    static List<String> withoutMe(Context c, List<String> people) {
        List<String> out = new ArrayList<>();
        for (String a : people) if (!isMe(c, a)) out.add(a);
        return out.isEmpty() ? people : out;
    }

    static List<String> addressesFor(String ids, Map<Long, String> addr) {
        List<String> out = new ArrayList<>();
        if (ids == null) return out;
        for (String s : ids.trim().split(" ")) {
            try { String a = addr.get(Long.parseLong(s)); if (a != null && !out.contains(a)) out.add(a); } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    static List<String> threadAddresses(Context c, long thread) {
        ContentResolver r = c.getContentResolver();
        try (Cursor q = r.query(CONVOS, new String[]{"_id", "recipient_ids"}, "_id=" + thread, null, null)) {
            if (q != null && q.moveToFirst()) return withoutMe(c, addressesFor(q.getString(1), canonical(r)));
        } catch (Exception ignored) { }
        // fallback: whoever texted in this thread
        List<String> out = new ArrayList<>();
        try (Cursor q = r.query(SMS, new String[]{"address"}, "thread_id=" + thread, null, "date DESC")) {
            while (q != null && q.moveToNext()) { String a = q.getString(0); if (a != null && !out.contains(a)) out.add(a); if (out.size() > 0) break; }
        } catch (Exception ignored) { }
        return out;
    }

    static Map<Long, Integer> unreadCounts(ContentResolver r) {
        Map<Long, Integer> m = new HashMap<>();
        try (Cursor q = r.query(SMS, new String[]{"thread_id"}, "read=0 AND type=1", null, null)) {
            while (q != null && q.moveToNext()) m.merge(q.getLong(0), 1, Integer::sum);
        } catch (Exception ignored) { }
        try (Cursor q = r.query(MMS, new String[]{"thread_id"}, "read=0 AND msg_box=1", null, null)) {
            while (q != null && q.moveToNext()) m.merge(q.getLong(0), 1, Integer::sum);
        } catch (Exception ignored) { }
        return m;
    }

    static int totalUnread(Context c) { int n = 0; for (int v : unreadCounts(c.getContentResolver()).values()) n += v; return n; }

    /** threads whose texts mention this word */
    static Set<Long> searchBodies(Context c, String word) {
        Set<Long> out = new HashSet<>();
        try (Cursor q = c.getContentResolver().query(SMS, new String[]{"thread_id"}, "body LIKE ?", new String[]{"%" + word + "%"}, "date DESC")) {
            while (q != null && q.moveToNext() && out.size() < 200) out.add(q.getLong(0));
        } catch (Exception ignored) { }
        return out;
    }

    static long threadFor(Context c, List<String> addresses) {
        try { return Telephony.Threads.getOrCreateThreadId(c, new HashSet<>(addresses)); } catch (Exception e) { return -1; }
    }

    // ---------- messages ----------

    /** a chat's texts, leaving out what's in the Deleted folder */
    static List<Msg> messages(Context c, long thread, int limit) {
        List<Msg> all = messagesAll(c, thread, limit);
        if (!Trash.touches(c, thread)) return all;
        List<Msg> out = new ArrayList<>();
        for (Msg m : all) if (!Trash.hides(c, thread, m)) out.add(m);
        return out;
    }

    static List<Msg> messagesAll(Context c, long thread, int limit) {
        ContentResolver r = c.getContentResolver();
        List<Msg> out = new ArrayList<>();
        Cursor q = null;
        try {
            String[] cols = {"_id", "address", "body", "date", "type", "status"};
            try { q = r.query(SMS, cols, "thread_id=" + thread, null, "date DESC LIMIT " + limit); }
            catch (Exception e) { q = r.query(SMS, cols, "thread_id=" + thread, null, "date DESC"); }
            int n = 0;
            while (q != null && q.moveToNext() && n++ < limit) {
                Msg m = new Msg();
                m.id = q.getLong(0); m.from = q.getString(1); m.body = q.getString(2); m.date = q.getLong(3);
                int type = q.getInt(4), st = q.getInt(5);
                m.dir = type == 1 ? IN : OUT;
                if (type == 2) m.status = st == 0 ? ST_DELIVERED : (st == 64 ? ST_FAILED : ST_SENT);
                else if (type == 4 || type == 6) m.status = ST_SENDING;
                else if (type == 5) m.status = ST_FAILED;
                if (type == 3) continue; // drafts
                out.add(m);
            }
        } catch (Exception ignored) { } finally { if (q != null) q.close(); }
        q = null;
        try {
            String[] cols = {"_id", "date", "msg_box", "sub", "m_type"};
            try { q = r.query(MMS, cols, "thread_id=" + thread, null, "date DESC LIMIT " + limit); }
            catch (Exception e) { q = r.query(MMS, cols, "thread_id=" + thread, null, "date DESC"); }
            int n = 0;
            while (q != null && q.moveToNext() && n++ < limit) {
                Msg m = new Msg();
                m.mms = true; m.id = q.getLong(0); m.date = q.getLong(1) * 1000L;
                int box = q.getInt(2);
                m.subject = q.getString(3);
                m.dir = box == 1 ? IN : OUT;
                m.status = box == 4 ? ST_SENDING : box == 5 ? ST_FAILED : box == 2 ? ST_SENT : ST_NONE;
                if (box == 3) continue;
                if (q.getInt(4) == 130) { m.notDownloaded = true; m.status = Mms.downloading(m.id) ? ST_WAITING : ST_NONE; }
                else readParts(c, m);
                if (m.dir == IN) m.from = mmsFrom(r, m.id);
                out.add(m);
            }
        } catch (Exception ignored) { } finally { if (q != null) q.close(); }
        Collections.sort(out, (a, b) -> Long.compare(a.date, b.date));
        if (out.size() > limit) out = new ArrayList<>(out.subList(out.size() - limit, out.size()));
        return out;
    }

    static void readParts(Context c, Msg m) {
        ContentResolver r = c.getContentResolver();
        StringBuilder text = new StringBuilder();
        try (Cursor p = r.query(PART, new String[]{"_id", "ct", "text", "_data", "name", "cl"}, "mid=" + m.id, null, "_id")) {
            while (p != null && p.moveToNext()) {
                long id = p.getLong(0); String ct = p.getString(1); if (ct == null) ct = "";
                Uri u = Uri.withAppendedPath(PART, String.valueOf(id));
                ct = ct.toLowerCase(Locale.US);
                if (ct.equals("application/smil")) continue;
                if (ct.startsWith("text/plain")) {
                    String t = p.getString(2);
                    if (t == null && p.getString(3) != null) t = readText(r, u);
                    if (t != null && !t.isEmpty()) { if (text.length() > 0) text.append('\n'); text.append(t); }
                } else if (ct.startsWith("image/")) {
                    m.pictures.add(u);
                } else {
                    String label = ct.startsWith("video/") ? "Video" : ct.startsWith("audio/") ? "Voice or audio clip"
                            : ct.contains("vcard") ? "Contact card" : ct.contains("calendar") ? "Calendar event" : "File";
                    m.files.add(new String[]{u.toString(), ct, label});
                }
            }
        } catch (Exception ignored) { }
        if (text.length() > 0) m.body = text.toString();
        else if (m.subject != null && !m.subject.isEmpty()) m.body = m.subject;
    }

    static String readText(ContentResolver r, Uri u) {
        try (InputStream in = r.openInputStream(u)) {
            if (in == null) return null;
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } catch (Exception e) { return null; }
    }

    static String mmsFrom(ContentResolver r, long id) {
        try (Cursor q = r.query(Uri.parse("content://mms/" + id + "/addr"), new String[]{"address"}, "type=137", null, null)) {
            if (q != null && q.moveToFirst()) return q.getString(0);
        } catch (Exception ignored) { }
        return null;
    }

    static void markRead(Context c, long thread) {
        ContentValues v = new ContentValues();
        v.put("read", 1); v.put("seen", 1);
        try { c.getContentResolver().update(SMS, v, "thread_id=" + thread + " AND (read=0 OR seen=0)", null); } catch (Exception ignored) { }
        try { c.getContentResolver().update(MMS, v, "thread_id=" + thread + " AND (read=0 OR seen=0)", null); } catch (Exception ignored) { }
    }

    static boolean deleteThread(Context c, long thread) {
        try { return c.getContentResolver().delete(Uri.parse("content://mms-sms/conversations/" + thread), null, null) > 0; } catch (Exception e) { return false; }
    }

    static boolean deleteMessage(Context c, Msg m) {
        try { return c.getContentResolver().delete(m.uri(), null, null) > 0; } catch (Exception e) { return false; }
    }

    /** newest unread texts in a thread, oldest first, for the notification */
    static List<Msg> unreadIn(Context c, long thread) {
        List<Msg> all = messages(c, thread, 30), out = new ArrayList<>();
        ContentResolver r = c.getContentResolver();
        Set<String> unread = new HashSet<>();
        try (Cursor q = r.query(SMS, new String[]{"_id"}, "thread_id=" + thread + " AND read=0 AND type=1", null, null)) {
            while (q != null && q.moveToNext()) unread.add("s" + q.getLong(0));
        } catch (Exception ignored) { }
        try (Cursor q = r.query(MMS, new String[]{"_id"}, "thread_id=" + thread + " AND read=0 AND msg_box=1", null, null)) {
            while (q != null && q.moveToNext()) unread.add("m" + q.getLong(0));
        } catch (Exception ignored) { }
        for (Msg m : all) if (unread.contains(m.key())) out.add(m);
        if (out.size() > 8) out = out.subList(out.size() - 8, out.size());
        return out;
    }

    static String preview(Msg m) {
        if (m.body != null && !m.body.isEmpty()) return m.body;
        if (!m.pictures.isEmpty()) return m.pictures.size() == 1 ? "Picture" : m.pictures.size() + " pictures";
        if (!m.files.isEmpty()) return m.files.get(0)[2];
        if (m.notDownloaded) return "Picture message";
        return "";
    }
}
