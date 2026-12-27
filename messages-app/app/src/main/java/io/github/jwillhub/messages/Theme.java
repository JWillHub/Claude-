package io.github.jwillhub.messages;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** The six colors every screen is drawn from. Saved on the phone; presets are starting points. */
final class Theme {
    static final String[] KEYS = {"bg", "panel", "theirs", "mine", "ink", "accent"};
    static final String[] NAMES = {"Background", "Chat panel", "Their balloons", "Your balloons", "Outlines and text", "Accent"};
    static final String[] HINTS = {
            "Behind everything", "The comic panel your chat sits in", "Messages people send you",
            "Messages you send", "Balloon outlines, header bar and words", "Titles, unread badges and buttons"};

    static final String[] PRESET_NAMES = {"Teal Classic", "Night Ink", "Sunday Paper", "Pop Art", "Purple Haze", "Forest", "Brick", "Midnight Blue"};
    static final int[][] PRESETS = {
            // bg, panel, theirs, mine, ink, accent
            {0xFF3E6E73, 0xFF4D8287, 0xFFF4F1E8, 0xFFF6E7A8, 0xFF1D1D1B, 0xFFF6E7A8},
            {0xFF1E2126, 0xFF2B3038, 0xFFE9E6DD, 0xFFFFD166, 0xFF0E0F11, 0xFFFFD166},
            {0xFFE9E1CF, 0xFFF5EFE0, 0xFFFFFFFF, 0xFFBFE3E0, 0xFF22201C, 0xFFD8432F},
            {0xFFD8432F, 0xFFE86A55, 0xFFFFF8E7, 0xFFFFE14D, 0xFF141414, 0xFFFFE14D},
            {0xFF4B3A6B, 0xFF5D4A80, 0xFFF3EEF8, 0xFFFFC2D6, 0xFF1A1424, 0xFFFFC2D6},
            {0xFF3F5A3C, 0xFF4E6B4A, 0xFFF1EEDF, 0xFFE8D27A, 0xFF1B2118, 0xFFE8D27A},
            {0xFF8A3B2E, 0xFF9C4C3E, 0xFFF6EBDD, 0xFFF2C46B, 0xFF231512, 0xFFF2C46B},
            {0xFF1F3354, 0xFF2C4468, 0xFFEEF1F6, 0xFF9FD8FF, 0xFF0C1322, 0xFF9FD8FF},
    };

    int bg, panel, theirs, mine, ink, accent;

    static Theme load(Context c) {
        SharedPreferences p = Prefs.get(c);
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

    /** ink if it reads on this color, else whichever of near-black or cream reads best */
    int textOn(int fill) {
        if (contrast(ink, fill) >= 4.5) return ink;
        return contrast(0xFF141414, fill) >= contrast(0xFFFBF8EF, fill) ? 0xFF141414 : 0xFFFBF8EF;
    }

    /** text sitting straight on the background or panel (dates, captions) */
    int onBg() { return contrast(theirs, bg) >= 3 ? theirs : textOn(bg); }

    /** text sitting straight on the panel color */
    int onPanel() { return contrast(theirs, panel) >= 3 ? theirs : textOn(panel); }

    /** the accent on the ink header bar: falls back to cream when the accent is too dark there */
    int accentOnInk() { return contrast(accent, ink) >= 3 ? accent : (contrast(0xFFFBF8EF, ink) >= 3 ? 0xFFFBF8EF : 0xFF141414); }

    static boolean dark(int c) { return lum(c) < 0.3; }

    static String hex(int c) { return String.format("#%06X", c & 0xFFFFFF); }
}
