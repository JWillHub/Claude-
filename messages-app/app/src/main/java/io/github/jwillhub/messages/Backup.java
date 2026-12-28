package io.github.jwillhub.messages;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.Telephony;

import com.google.android.mms.ContentType;
import com.google.android.mms.pdu_alt.CharacterSets;
import com.google.android.mms.pdu_alt.EncodedStringValue;
import com.google.android.mms.pdu_alt.PduBody;
import com.google.android.mms.pdu_alt.PduPart;
import com.google.android.mms.pdu_alt.PduPersister;
import com.google.android.mms.pdu_alt.RetrieveConf;
import com.google.android.mms.pdu_alt.SendReq;
import com.google.android.mms.pdu_alt.MultimediaMessagePdu;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Saves every text to one file you pick (Drive, Downloads...) and puts them back from it.
 * Plain texts come back whole; picture and group texts come back with their words, not their pictures.
 */
final class Backup {
    static final class Result { int sms, mms, skipped; String error; }

    static Result save(Context c, Uri out) {
        Result r = new Result();
        ContentResolver cr = c.getContentResolver();
        try (OutputStream os = cr.openOutputStream(out, "wt"); Writer w = new OutputStreamWriter(os, StandardCharsets.UTF_8)) {
            w.write("{\"app\":\"Comic\",\"version\":1,\"saved\":" + System.currentTimeMillis() + ",\"sms\":[");
            boolean first = true;
            try (Cursor q = cr.query(Data.SMS, new String[]{"address", "body", "date", "date_sent", "type", "read", "status"}, null, null, "date ASC")) {
                while (q != null && q.moveToNext()) {
                    int type = q.getInt(4);
                    if (type == 3) continue; // drafts
                    JSONObject o = new JSONObject();
                    o.put("address", q.getString(0)); o.put("body", q.getString(1)); o.put("date", q.getLong(2));
                    o.put("date_sent", q.getLong(3)); o.put("type", type == 4 || type == 6 ? 5 : type); o.put("read", q.getInt(5)); o.put("status", q.getInt(6));
                    w.write((first ? "" : ",") + o); first = false; r.sms++;
                }
            }
            w.write("],\"mms\":[");
            first = true;
            try (Cursor q = cr.query(Data.MMS, new String[]{"_id", "date", "msg_box", "read", "m_type"}, null, null, "date ASC")) {
                while (q != null && q.moveToNext()) {
                    int box = q.getInt(2);
                    if ((box != 1 && box != 2) || q.getInt(4) == 130) continue;
                    long id = q.getLong(0);
                    Data.Msg m = new Data.Msg(); m.id = id; m.mms = true;
                    Data.readParts(c, m);
                    JSONObject o = new JSONObject();
                    o.put("date", q.getLong(1)); o.put("box", box); o.put("read", q.getInt(3));
                    o.put("text", m.body == null ? "" : m.body); o.put("pictures", m.pictures.size());
                    JSONArray to = new JSONArray(); String from = null;
                    try (Cursor a = cr.query(Uri.parse("content://mms/" + id + "/addr"), new String[]{"address", "type"}, null, null, null)) {
                        while (a != null && a.moveToNext()) {
                            String ad = a.getString(0); int t = a.getInt(1);
                            if (ad == null || ad.equals("insert-address-token")) continue;
                            if (t == 137) from = ad; else if (t == 151 || t == 130 || t == 129) to.put(ad);
                        }
                    }
                    o.put("from", from == null ? "" : from); o.put("to", to);
                    w.write((first ? "" : ",") + o); first = false; r.mms++;
                }
            }
            w.write("]}");
        } catch (Exception e) { r.error = e.getMessage() == null ? e.toString() : e.getMessage(); }
        return r;
    }

    static Result restore(Context c, Uri in) {
        Result r = new Result();
        ContentResolver cr = c.getContentResolver();
        try {
            StringBuilder sb = new StringBuilder();
            try (InputStream is = cr.openInputStream(in); BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                char[] buf = new char[65536]; int n;
                while ((n = br.read(buf)) > 0) sb.append(buf, 0, n);
            }
            JSONObject root = new JSONObject(sb.toString());
            if (!"Comic".equals(root.optString("app"))) { r.error = "That file isn't a backup from this app."; return r; }

            Set<String> have = new HashSet<>();
            try (Cursor q = cr.query(Data.SMS, new String[]{"date", "body"}, null, null, null)) {
                while (q != null && q.moveToNext()) have.add(q.getLong(0) + "|" + q.getString(1));
            }
            JSONArray sms = root.optJSONArray("sms");
            for (int i = 0; sms != null && i < sms.length(); i++) {
                JSONObject o = sms.getJSONObject(i);
                String body = o.optString("body", ""), addr = o.optString("address", "");
                long date = o.optLong("date");
                if (addr.isEmpty() || have.contains(date + "|" + body)) { r.skipped++; continue; }
                ContentValues v = new ContentValues();
                v.put("address", addr); v.put("body", body); v.put("date", date); v.put("date_sent", o.optLong("date_sent"));
                v.put("type", o.optInt("type", 1)); v.put("read", o.optInt("read", 1)); v.put("seen", 1); v.put("status", o.optInt("status", -1));
                v.put("thread_id", Data.threadFor(c, Collections.singletonList(addr)));
                if (cr.insert(Uri.parse("content://sms"), v) != null) r.sms++;
            }

            Set<Long> mmsDates = new HashSet<>();
            try (Cursor q = cr.query(Data.MMS, new String[]{"date"}, null, null, null)) {
                while (q != null && q.moveToNext()) mmsDates.add(q.getLong(0));
            }
            JSONArray mms = root.optJSONArray("mms");
            PduPersister pp = PduPersister.getPduPersister(c);
            int sub = Sender.subId();
            for (int i = 0; mms != null && i < mms.length(); i++) {
                JSONObject o = mms.getJSONObject(i);
                long date = o.optLong("date");
                String text = o.optString("text", "");
                if (mmsDates.contains(date)) { r.skipped++; continue; }
                if (text.isEmpty()) text = o.optInt("pictures") > 0 ? "[Picture]" : "";
                if (text.isEmpty()) { r.skipped++; continue; }
                List<String> to = new ArrayList<>();
                JSONArray ta = o.optJSONArray("to");
                for (int k = 0; ta != null && k < ta.length(); k++) to.add(ta.getString(k));
                PduBody body = new PduBody();
                PduPart p = new PduPart();
                p.setCharset(CharacterSets.UTF_8); p.setContentType(ContentType.TEXT_PLAIN.getBytes());
                p.setContentLocation("text_0.txt".getBytes()); p.setContentId("<text_0>".getBytes());
                p.setData(text.getBytes(StandardCharsets.UTF_8));
                body.addPart(p);
                Uri row;
                try {
                    if (o.optInt("box") == 1) {
                        RetrieveConf rc = new RetrieveConf();
                        String from = o.optString("from", "");
                        if (!from.isEmpty()) rc.setFrom(new EncodedStringValue(from));
                        for (String a : to) rc.addTo(new EncodedStringValue(a));
                        rc.setContentType("application/vnd.wap.multipart.related".getBytes());
                        fill(rc, body, date);
                        try { row = pp.persist(rc, Telephony.Mms.Inbox.CONTENT_URI, true, true, null, sub); }
                        catch (SecurityException e) { row = pp.persist(rc, Telephony.Mms.Inbox.CONTENT_URI, true, false, null, sub); }
                    } else {
                        if (to.isEmpty()) { r.skipped++; continue; }
                        SendReq req = new SendReq();
                        req.setTo(EncodedStringValue.encodeStrings(to.toArray(new String[0])));
                        fill(req, body, date);
                        row = pp.persist(req, Telephony.Mms.Sent.CONTENT_URI, true, true, null, sub);
                    }
                } catch (Exception e) { r.skipped++; continue; }
                if (row == null) { r.skipped++; continue; }
                ContentValues v = new ContentValues();
                v.put("date", date); v.put("read", o.optInt("read", 1)); v.put("seen", 1);
                cr.update(row, v, null, null);
                r.mms++;
            }
        } catch (Exception e) { r.error = e.getMessage() == null ? e.toString() : e.getMessage(); }
        return r;
    }

    private static void fill(MultimediaMessagePdu pdu, PduBody body, long date) {
        pdu.setBody(body);
        pdu.setDate(date);
    }
}
