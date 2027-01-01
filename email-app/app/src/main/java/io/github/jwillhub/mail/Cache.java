package io.github.jwillhub.mail;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Keeps the last list of each folder on the phone, so the inbox shows at once while it checks for new mail. */
final class Cache {
    private static File file(Context c, String id, String folder) {
        return new File(c.getFilesDir(), "list-" + id + "-" + folder.replaceAll("[^A-Za-z0-9]", "_") + ".json");
    }

    static void save(Context c, String id, String folder, List<Msg> list, int unread) {
        try {
            JSONObject j = new JSONObject();
            j.put("unread", unread);
            j.put("list", Msg.toJson(list.size() > 200 ? list.subList(0, 200) : list));
            Files.write(file(c, id, folder).toPath(), j.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    static List<Msg> list(Context c, String id, String folder) {
        try {
            JSONObject j = new JSONObject(new String(Files.readAllBytes(file(c, id, folder).toPath()), StandardCharsets.UTF_8));
            return Msg.fromJson(j.getJSONArray("list"));
        } catch (Exception e) { return new ArrayList<>(); }
    }

    static int unread(Context c, String id) {
        try {
            JSONObject j = new JSONObject(new String(Files.readAllBytes(file(c, id, "INBOX").toPath()), StandardCharsets.UTF_8));
            return j.optInt("unread");
        } catch (Exception e) { return 0; }
    }

    static void clear(Context c, String id) {
        File[] fs = c.getFilesDir().listFiles();
        if (fs != null) for (File f : fs) if (f.getName().startsWith("list-" + id + "-")) f.delete();
    }
}
