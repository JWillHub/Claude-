package io.github.jwillhub.messages;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** The six colors every screen is drawn from. Saved on the phone; presets are starting points. */
final class Theme {
    static final String[] KEYS = {"bg", "panel", "theirs", "mine", "ink", "accent"};
    static final String[] NAMES = {"Background", "Card", "Their bubbles", "Your bubbles", "Text", "Accent"};

    static final String[] PRESET_NAMES = {"Night", "Drift", "Aurora", "Ember", "Forest", "Black"};
    static final int[][] PRESETS = {
            // bg, card, theirs, mine, text, accent
            {0xFF0B1633, 0xFF0A1128, 0xFF1C2A57, 0xFFA8C8FF, 0xFFEEF3FF, 0xFFA8C8FF},
            {0xFF062629, 0xFF041C1F, 0xFF123E42, 0xFF86E3D2, 0xFFE9FBF8, 0xFF86E3D2},
            {0xFF130B26, 0xFF0F081F, 0xFF2A1C4D, 0xFFE6C8FF, 0xFFF6EEFF, 0xFFE6C8FF},
            {0xFF21150F, 0xFF1A100B, 0xFF3B2A20, 0xFFFFC48A, 0xFFFFF3E8, 0xFFFFC48A},
            {0xFF0B1F17, 0xFF081811, 0xFF18392C, 0xFFB4F0A6, 0xFFEDFBEF, 0xFFB4F0A6},
            {0xFF000000, 0xFF111113, 0xFF1F1F22, 0xFFFFFFFF, 0xFFF4F4F5, 0xFFFFFFFF},
    };

    int bg, panel, theirs, mine, ink, accent;

    static Theme load(Context c) {
        SharedPreferences p = Prefs.get(c);
        if (!p.getBoolean("sleek", false)) {
            // the comic look is gone: start everyone on Night, and on the new font unless they picked another
            SharedPreferences.Editor e = p.edit().putBoolean("sleek", true);
            int[] n = PRESETS[0];
            e.putInt("c_bg", n[0]).putInt("c_panel", n[1]).putInt("c_theirs", n[2]).putInt("c_mine", n[3]).putInt("c_ink", n[4]).putInt("c_accent", n[5]);
            if ("comic".equals(p.getString("font", "comic"))) e.putString("font", "sora");
            if (p.getInt("wall", 0) == 1) e.putInt("wall", 0);
            e.commit();
        }
        Theme t = new Theme();
        int[] d = PRESETS[0];
        t.bg = p.getInt("c_bg", d[0]); t.panel = p.getInt("c_panel", d[1]); t.theirs = p.getInt("c_theirs", d[2]);
        t.mine = p.getInt("c_mine", d[3]); t.ink = p.getInt("c_ink", d[4]); t.accent = p.getInt("c_accent", d[5]);
        return t;
    }

    void save(Context c) {
        Prefs.get(c).edit().putInt("c_bg", bg).putInt("c_panel", panel).putInt("c_theirs", theirs)
                .putInt("c_mine", mine).putInt("c_ink", ink).putInt("c_accent", accent).apply();
    }

    int get(int i) { return new int[]{bg, panel, theirs, mine, ink, accent}[i]; }

    void set(int i, int v) {
        v |= 0xFF000000;
        switch (i) { case 0: bg = v; break; case 1: panel = v; break; case 2: theirs = v; break;
            case 3: mine = v; break; case 4: ink = v; break; default: accent = v; }
    }

    void apply(int[] preset) { bg = preset[0]; panel = preset[1]; theirs = preset[2]; mine = preset[3]; ink = preset[4]; accent = preset[5]; }

    int presetIndex() {
        for (int i = 0; i < PRESETS.length; i++) {
            int[] p = PRESETS[i];
            if (p[0] == bg && p[1] == panel && p[2] == theirs && p[3] == mine && p[4] == ink && p[5] == accent) return i;
        }
        return -1;
    }

    Theme copy() { Theme t = new Theme(); t.bg = bg; t.panel = panel; t.theirs = theirs; t.mine = mine; t.ink = ink; t.accent = accent; return t; }

    // ---- readable text on any color ----
    static double lum(int c) {
        double r = ch(Color.red(c)), g = ch(Color.green(c)), b = ch(Color.blue(c));
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }
    private static double ch(int v) { double s = v / 255.0; return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4); }
    static double contrast(int a, int b) { double x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); }

    /** the text color if it reads on this color, else a deep shade of the background or near-white */
    int textOn(int fill) {
        if (contrast(ink, fill) >= 4.5) return ink;
        int deep = Ui.mix(bg, 0xFF000000, 0.35f);
        if (contrast(deep, fill) >= 4.5) return deep;
        return contrast(0xFF101014, fill) >= contrast(0xFFF6F6F8, fill) ? 0xFF101014 : 0xFFF6F6F8;
    }

    /** text sitting straight on the background */
    int onBg() { return textOn(bg); }

    /** text sitting straight on the card color */
    int onPanel() { return textOn(panel); }

    /** titles and icons at the top of each screen, on the background */
    int accentOnInk() { return textOn(bg); }

    static boolean dark(int c) { return lum(c) < 0.3; }

    static String hex(int c) { return String.format("#%06X", c & 0xFFFFFF); }
}
