package io.github.jwillhub.mail;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One row of the inbox list. */
final class Msg {
    long uid;
    String fromName = "", fromAddr = "", subject = "", preview = "";
    long date;
    boolean seen, attach;

    JSONObject json() {
        JSONObject j = new JSONObject();
        try {
            j.put("u", uid); j.put("n", fromName); j.put("a", fromAddr); j.put("s", subject); j.put("p", preview);
            j.put("d", date); j.put("r", seen); j.put("x", attach);
        } catch (Exception ignored) { }
        return j;
    }

    static Msg from(JSONObject j) {
        Msg m = new Msg();
        m.uid = j.optLong("u"); m.fromName = j.optString("n"); m.fromAddr = j.optString("a"); m.subject = j.optString("s");
        m.preview = j.optString("p"); m.date = j.optLong("d"); m.seen = j.optBoolean("r"); m.attach = j.optBoolean("x");
        return m;
    }

    String who() { return fromName == null || fromName.isEmpty() ? fromAddr : fromName; }

    static JSONArray toJson(List<Msg> l) { JSONArray a = new JSONArray(); for (Msg m : l) a.put(m.json()); return a; }
    static List<Msg> fromJson(JSONArray a) {
        List<Msg> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) { JSONObject j = a.optJSONObject(i); if (j != null) l.add(from(j)); }
        return l;
    }
}
