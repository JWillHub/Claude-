package io.github.jwillhub.messages;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static SharedPreferences get(Context c) { return c.getSharedPreferences("comic", Context.MODE_PRIVATE); }
    static boolean notify(Context c) { return get(c).getBoolean("notify", true); }
    static boolean preview(Context c) { return get(c).getBoolean("preview", true); }
    static boolean names(Context c) { return get(c).getBoolean("group_names", true); }
    static boolean enterSends(Context c) { return get(c).getBoolean("enter_sends", false); }
    static boolean circles(Context c) { return get(c).getBoolean("circles", true); }
    static boolean tails(Context c) { return get(c).getBoolean("tails", true); }
    /** 0 small, 1 normal, 2 large */
    static int size(Context c) { return get(c).getInt("size", 1); }
    static float textSp(Context c) { return new float[]{14f, 16f, 19f}[Math.max(0, Math.min(2, size(c)))]; }
}
