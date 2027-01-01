package io.github.jwillhub.messages;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Shared comic-book pieces: fonts, ink outlines, header bar, buttons and dialogs. */
final class Ui {
    // ---------- fonts: picked in Settings, Comic by default ----------

    static final String[] FONTS = {"comic", "hand", "easy", "phone", "serif"};
    static final String[] FONT_NAMES = {"Comic", "Handwritten", "Easy to read", "Phone's own font", "Classic serif"};
    private static final java.util.Map<String, Typeface> FACES = new java.util.HashMap<>();

    static String font(Context c) {
        String f = Prefs.get(c).getString("font", "comic");
        for (String k : FONTS) if (k.equals(f)) return f;
        return "comic";
    }

    /** style: 0 regular, 1 bold, 2 bold italic (titles and names) */
    static Typeface face(Context c, String font, int style) {
        String key = font + style;
        Typeface got = FACES.get(key);
        if (got != null) return got;
        int sys = style == 0 ? Typeface.NORMAL : style == 1 ? Typeface.BOLD : Typeface.BOLD_ITALIC;
        try {
            switch (font) {
                case "hand": // one weight only; the phone thickens it for bold
                    got = Typeface.create(Typeface.createFromAsset(c.getAssets(), "patrickhand.ttf"), style == 0 ? Typeface.NORMAL : Typeface.BOLD);
                    break;
                case "easy":
                    got = Typeface.createFromAsset(c.getAssets(), style == 0 ? "atkinson.ttf" : style == 1 ? "atkinson-bold.ttf" : "atkinson-bolditalic.ttf");
                    break;
                case "phone": got = Typeface.create(Typeface.DEFAULT, sys); break;
                case "serif": got = Typeface.create(Typeface.SERIF, sys); break;
                default:
                    got = Typeface.createFromAsset(c.getAssets(), style == 0 ? "comicneue.ttf" : style == 1 ? "comicneue-bold.ttf" : "comicneue-bolditalic.ttf");
            }
        } catch (Exception e) { got = Typeface.create(Typeface.DEFAULT, sys); }
        FACES.put(key, got);
        return got;
    }

    /** titles and names */
    static Typeface headline(Context c) { return face(c, font(c), 2); }
    static Typeface comic(Context c) { return face(c, font(c), 1); }
    static Typeface comicRegular(Context c) { return face(c, font(c), 0); }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static TextView title(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTypeface(headline(c)); t.setTextColor(color);
        t.setLetterSpacing(0f); t.setIncludeFontPadding(false);
        return t;
    }

    static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTypeface(comic(c)); t.setTextColor(color);
        t.setIncludeFontPadding(false); t.setLineSpacing(0, 1.18f);
        return t;
    }

    static GradientDrawable box(int fill, float radius, int stroke, int strokeW) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(radius);
        if (strokeW > 0) g.setStroke(strokeW, stroke);
        return g;
    }

    /** an outlined comic panel */
    static GradientDrawable panel(Context c, int fill, int ink) { return box(fill, dp(c, 6), ink, dp(c, 3)); }

    static Drawable press(Drawable base, int ink) {
        return new RippleDrawable(ColorStateList.valueOf(withAlpha(ink, 0x33)), base, null);
    }

    static int withAlpha(int color, int alpha) { return (color & 0x00FFFFFF) | (alpha << 24); }

    static int mix(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    static void clipRound(View v, float radius) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) { o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius); }
        });
        v.setClipToOutline(true);
    }

    static void clipOval(View v) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) { o.setOval(0, 0, view.getWidth(), view.getHeight()); }
        });
        v.setClipToOutline(true);
    }

    /** a round outlined button holding one icon */
    static ImageView iconButton(Context c, String icon, int fill, int ink, int iconColor, int sizeDp, String label) {
        ImageView b = new ImageView(c);
        b.setImageDrawable(new Icon(icon, iconColor, dp(c, 2.4f)));
        int p = dp(c, sizeDp * 0.26f);
        b.setPadding(p, p, p, p);
        b.setBackground(press(fill == 0 ? new ColorDrawable(0) : box(fill, dp(c, sizeDp / 2f), ink, dp(c, 3)), ink));
        b.setContentDescription(label);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return b;
    }

    /** a bare icon for the dark header bar */
    static ImageView barIcon(Context c, String icon, int color, String label) {
        ImageView b = new ImageView(c);
        b.setImageDrawable(new Icon(icon, color, dp(c, 2.4f)));
        int p = dp(c, 10);
        b.setPadding(p, p, p, p);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(withAlpha(color, 0x40)), null, new android.graphics.drawable.ShapeDrawable(new android.graphics.drawable.shapes.OvalShape())));
        b.setFocusable(false);
        b.setContentDescription(label);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 44), dp(c, 44)));
        return b;
    }

    /** a word button, filled and outlined like a balloon */
    static TextView pill(Context c, String s, int fill, int ink, Theme t) {
        TextView b = title(c, s, 20, t.textOn(fill));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 20), dp(c, 10), dp(c, 20), dp(c, 9));
        b.setMinHeight(dp(c, 50));
        b.setBackground(press(box(fill, dp(c, 25), ink, dp(c, 3)), ink));
        return b;
    }

    /** the outlined box every screen sits in: dark header strip on top, panel color under it, one shared outline */
    static LinearLayout joinedBox(Context c, Theme t) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(t.panel);
        box.setForeground(box(0, dp(c, 6), t.ink, dp(c, 3)));
        clipRound(box, dp(c, 6));
        return box;
    }

    /** makes the typing cursor, selected-text highlight and drag handles stand out on any field color */
    static void selection(android.widget.EditText e, Theme t, int fill) {
        int[] picks = {0xFF2F6BFF, 0xFFE0218A, 0xFFFF7A00, 0xFF00A86B, 0xFFFFD54A, 0xFF7FD3FF};
        int best = picks[0]; double bestC = 0;
        for (int p : picks) { double c = Theme.contrast(p, fill); if (c > bestC) { bestC = c; best = p; } }
        e.setHighlightColor(withAlpha(best, 0x80));
        try {
            Drawable l = e.getTextSelectHandleLeft(), r = e.getTextSelectHandleRight(), m = e.getTextSelectHandle();
            if (l != null) { l = l.mutate(); l.setTint(best); e.setTextSelectHandleLeft(l); }
            if (r != null) { r = r.mutate(); r.setTint(best); e.setTextSelectHandleRight(r); }
            if (m != null) { m = m.mutate(); m.setTint(best); e.setTextSelectHandle(m); }
            GradientDrawable cur = new GradientDrawable();
            cur.setColor(t.textOn(fill));
            cur.setSize(dp(e.getContext(), 2), -1);
            e.setTextCursorDrawable(cur);
        } catch (Exception ignored) { }
    }

    /** the black header strip at the top of each screen */
    static LinearLayout bar(Context c, Theme t) {
        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(c, 4), dp(c, 6), dp(c, 8), dp(c, 6));
        bar.setBackground(box(t.ink, dp(c, 6), 0, 0));
        bar.setMinimumHeight(dp(c, 60));
        bar.setTag("bar");
        return bar;
    }

    /** a caption box like the narration boxes in comics: used for day breaks and notes */
    static TextView caption(Context c, String s, Theme t) {
        TextView v = title(c, s, 14, t.textOn(t.accent));
        v.setPadding(dp(c, 10), dp(c, 5), dp(c, 10), dp(c, 4));
        v.setBackground(box(t.accent, dp(c, 2), t.ink, dp(c, 2.5f)));
        v.setRotation(-1.5f);
        return v;
    }

    /** pads the screen so nothing sits under the status bar, camera hole or nav bar */
    static void fitInsets(View root, int extraDp) {
        Context c = root.getContext();
        int extra = dp(c, extraDp);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets s = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(s.left + extra, s.top + extra / 2, s.right + extra, s.bottom + extra);
            return WindowInsets.CONSUMED;
        });
    }

    /**
     * Full screen, edge to edge: the first child (the joined box) loses its outline and margin, its dark header
     * strips run up under the status bar, and anything below the box (typing bar and such) keeps a small side gap.
     */
    static void fullScreen(LinearLayout col, Theme t) {
        Context c = col.getContext();
        col.setBackgroundColor(t.panel);
        col.setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets s = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            boolean below = col.getChildCount() > 1;
            v.setPadding(s.left, 0, s.right, s.bottom + (below ? dp(c, 10) : 0));
            if (col.getChildCount() > 0 && col.getChildAt(0) instanceof ViewGroup) {
                ViewGroup box = (ViewGroup) col.getChildAt(0);
                box.setForeground(null);
                box.setClipToOutline(false);
                for (int i = 0; i < box.getChildCount(); i++) {
                    View h = box.getChildAt(i);
                    if (!"bar".equals(h.getTag())) continue;
                    h.setBackgroundColor(t.ink);
                    h.setPadding(h.getPaddingLeft(), dp(c, 6) + s.top, h.getPaddingRight(), h.getPaddingBottom());
                    h.setMinimumHeight(dp(c, 60) + s.top);
                }
            }
            if (!"fs".equals(col.getTag())) {
                col.setTag("fs");
                for (int i = 1; i < col.getChildCount(); i++) {
                    View ch = col.getChildAt(i);
                    if (ch.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                        ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) ch.getLayoutParams();
                        m.leftMargin += dp(c, 12); m.rightMargin += dp(c, 12);
                        ch.setLayoutParams(m);
                    }
                }
            }
            return WindowInsets.CONSUMED;
        });
        if (c instanceof Activity) {
            Window w = ((Activity) c).getWindow();
            w.getDecorView().setBackgroundColor(t.panel);
            int light = (Theme.dark(t.ink) ? 0 : android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
                    | (Theme.dark(t.panel) ? 0 : android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            w.getInsetsController().setSystemBarsAppearance(light,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }
    }

    static void edgeToEdge(Activity a, Theme t) {
        Window w = a.getWindow();
        w.setDecorFitsSystemWindows(false);
        w.setNavigationBarContrastEnforced(false);
        w.setStatusBarContrastEnforced(false);
        w.getDecorView().setBackgroundColor(t.bg);
        boolean light = !Theme.dark(t.bg);
        w.getInsetsController().setSystemBarsAppearance(light ? (android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS) : 0,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
    }

    // ---------- dialogs ----------

    interface Choice { void pick(int which); }

    static Dialog sheet(Context c, Theme t, String heading, View body) {
        Dialog d = new Dialog(c, R.style.Sheet);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 18), dp(c, 16), dp(c, 18), dp(c, 16));
        box.setBackground(panel(c, t.theirs, t.ink));
        if (heading != null) {
            TextView h = title(c, heading, 26, t.textOn(t.theirs));
            h.setPadding(0, 0, 0, dp(c, 10));
            box.addView(h);
        }
        if (body != null) box.addView(body);
        d.setContentView(box);
        return d;
    }

    static void confirm(Context c, Theme t, String heading, String message, String yes, Runnable onYes) {
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        if (message != null) {
            TextView m = text(c, message, 16, t.textOn(t.theirs));
            m.setPadding(0, 0, 0, dp(c, 16));
            body.addView(m);
        }
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.END);
        Dialog[] d = new Dialog[1];
        TextView no = pill(c, "Cancel", t.theirs, t.ink, t);
        TextView ok = pill(c, yes, t.accent, t.ink, t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(c, 10);
        row.addView(no); row.addView(ok, lp);
        body.addView(row);
        d[0] = sheet(c, t, heading, body);
        no.setOnClickListener(v -> d[0].dismiss());
        ok.setOnClickListener(v -> { d[0].dismiss(); onYes.run(); });
        d[0].show();
    }

    static void choose(Context c, Theme t, String heading, String[] items, String[] icons, Choice onPick) {
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        Dialog[] d = new Dialog[1];
        int fg = t.textOn(t.theirs);
        for (int i = 0; i < items.length; i++) {
            final int which = i;
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(c, 6), dp(c, 12), dp(c, 6), dp(c, 12));
            row.setBackground(press(new ColorDrawable(0), t.ink));
            if (icons != null && icons[i] != null) {
                ImageView ic = new ImageView(c);
                ic.setImageDrawable(new Icon(icons[i], fg, dp(c, 2.2f)));
                row.addView(ic, new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)));
            }
            TextView l = text(c, items[i], 18, fg);
            l.setPadding(dp(c, 14), 0, 0, 0);
            row.addView(l);
            row.setOnClickListener(v -> { d[0].dismiss(); onPick.pick(which); });
            list.addView(row);
        }
        View body = list;
        if (items.length > 8) { ScrollView sv = new ScrollView(c); sv.addView(list); body = sv; }
        d[0] = sheet(c, t, heading, body);
        d[0].show();
    }

    /** a round avatar with the person's initial */
    static TextView avatar(Context c, String name, int sizeDp, Theme t, int fill) {
        TextView a = title(c, initial(name), sizeDp * 0.48f, t.textOn(fill));
        a.setGravity(Gravity.CENTER);
        a.setBackground(box(fill, dp(c, sizeDp / 2f), t.ink, dp(c, 2.5f)));
        a.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        a.setPadding(0, dp(c, 2), 0, 0);
        return a;
    }

    static String initial(String name) {
        if (TextUtils.isEmpty(name)) return "?";
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (Character.isLetter(ch)) return String.valueOf(Character.toUpperCase(ch));
        }
        return "#";
    }

    /** a few soft avatar fills picked from the theme, so people are told apart in groups */
    static int personColor(Theme t, String key) {
        int[] pool = {t.mine, t.accent, Ui.mix(t.theirs, t.bg, 0.35f), Ui.mix(t.mine, t.bg, 0.3f), Ui.mix(t.accent, t.theirs, 0.5f)};
        int h = key == null ? 0 : Math.abs(key.hashCode());
        return pool[h % pool.length];
    }

    static FrameLayout.LayoutParams frame(int w, int h, int gravity) { FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h); lp.gravity = gravity; return lp; }
    static LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); }
}
