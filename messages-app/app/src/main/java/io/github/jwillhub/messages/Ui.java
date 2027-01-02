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

/** Shared pieces: fonts, cards, header bar, buttons and dialogs. */
final class Ui {
    // ---------- fonts: picked in Settings, Sora by default ----------

    static final String[] FONTS = {"sora", "comic", "hand", "easy", "phone", "serif"};
    static final String[] FONT_NAMES = {"Sora", "Comic", "Handwritten", "Easy to read", "Phone's own font", "Classic serif"};
    private static final java.util.Map<String, Typeface> FACES = new java.util.HashMap<>();

    static String font(Context c) {
        String f = Prefs.get(c).getString("font", "sora");
        for (String k : FONTS) if (k.equals(f)) return f;
        return "sora";
    }

    /** style: 0 light, 1 body, 2 titles and names, 3 medium. Nothing is bold or slanted: every style is a plain weight. */
    static Typeface face(Context c, String font, int style) {
        String key = font + style;
        Typeface got = FACES.get(key);
        if (got != null) return got;
        try {
            switch (font) {
                case "sora":
                    got = new Typeface.Builder(c.getAssets(), "sora.ttf").setFontVariationSettings("'wght' " + (style == 0 ? 300 : 400)).build();
                    if (got == null) got = Typeface.DEFAULT;
                    break;
                case "hand": got = Typeface.createFromAsset(c.getAssets(), "patrickhand.ttf"); break;
                case "easy": got = Typeface.createFromAsset(c.getAssets(), "atkinson.ttf"); break;
                case "phone": got = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL); break;
                case "serif": got = Typeface.create(Typeface.SERIF, Typeface.NORMAL); break;
                default: got = Typeface.createFromAsset(c.getAssets(), "comicneue.ttf");
            }
        } catch (Exception e) { got = Typeface.DEFAULT; }
        FACES.put(key, got);
        return got;
    }

    /** titles and names */
    static Typeface headline(Context c) { return face(c, font(c), 2); }
    static Typeface comic(Context c) { return face(c, font(c), 1); }
    static Typeface comicRegular(Context c) { return face(c, font(c), 0); }
    static Typeface medium(Context c) { return face(c, font(c), 3); }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static TextView title(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTypeface(headline(c)); t.setTextColor(color);
        t.setLetterSpacing(sp >= 26 ? -0.02f : 0f); t.setIncludeFontPadding(false);
        return t;
    }

    static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTypeface(comic(c)); t.setTextColor(color);
        t.setIncludeFontPadding(false); t.setLineSpacing(0, 1.22f);
        return t;
    }

    /** a filled rounded shape; the sleek look has no outlines, so the stroke is ignored (use ring for one) */
    static GradientDrawable box(int fill, float radius, int stroke, int strokeW) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(radius);
        return g;
    }

    /** a filled rounded shape with a thin outline, for things that are picked */
    static GradientDrawable ring(int fill, float radius, int stroke, int strokeW) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(radius);
        if (strokeW > 0) g.setStroke(strokeW, stroke);
        return g;
    }

    /** a rounded card */
    static GradientDrawable panel(Context c, int fill, int ink) { return box(fill, dp(c, 22), 0, 0); }

    /** the see-through card color that lets the moving background show through */
    static int card(Theme t) { return withAlpha(t.panel, 0xC4); }

    /** a soft field or button color that sits on the card or background */
    static int soft(Theme t) { return withAlpha(mix(t.theirs, t.panel, 0.35f), 0xE6); }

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
        b.setImageDrawable(new Icon(icon, iconColor, dp(c, 1.9f)));
        int p = dp(c, sizeDp * 0.27f);
        b.setPadding(p, p, p, p);
        b.setBackground(press(fill == 0 ? new ColorDrawable(0) : box(fill, dp(c, sizeDp / 2f), ink, dp(c, 3)), ink));
        b.setContentDescription(label);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return b;
    }

    /** a bare icon for the dark header bar */
    static ImageView barIcon(Context c, String icon, int color, String label) {
        ImageView b = new ImageView(c);
        b.setImageDrawable(new Icon(icon, color, dp(c, 1.9f)));
        int p = dp(c, 11);
        b.setPadding(p, p, p, p);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(withAlpha(color, 0x40)), null, new android.graphics.drawable.ShapeDrawable(new android.graphics.drawable.shapes.OvalShape())));
        b.setFocusable(false);
        b.setContentDescription(label);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 44), dp(c, 44)));
        return b;
    }

    /** a rounded word button */
    static TextView pill(Context c, String s, int fill, int ink, Theme t) {
        TextView b = title(c, s, 15, t.textOn(fill));
        b.setTypeface(medium(c));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 20), dp(c, 10), dp(c, 20), dp(c, 10));
        b.setMinHeight(dp(c, 50));
        b.setBackground(press(box(fill, dp(c, 25), ink, dp(c, 3)), ink));
        return b;
    }

    /** what every screen sits in: the header on top, the screen's content under it, over the moving background */
    static LinearLayout joinedBox(Context c, Theme t) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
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

    /** the header at the top of each screen */
    static LinearLayout bar(Context c, Theme t) {
        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(c, 6), dp(c, 6), dp(c, 8), dp(c, 6));
        bar.setMinimumHeight(dp(c, 60));
        bar.setTag("bar");
        return bar;
    }

    /** a small quiet label: day breaks and section names */
    static TextView caption(Context c, String s, Theme t) {
        TextView v = text(c, s, 12, withAlpha(t.onBg(), 0x8C));
        v.setTypeface(comicRegular(c));
        v.setPadding(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4));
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
        col.setBackgroundColor(0);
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
                    h.setBackgroundColor(0);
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
            w.getDecorView().setBackgroundColor(t.bg);
            int light = Theme.dark(t.bg) ? 0 : (android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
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
        box.setPadding(dp(c, 20), dp(c, 20), dp(c, 20), dp(c, 16));
        box.setBackground(box(mix(t.theirs, t.panel, 0.25f), dp(c, 28), 0, 0));
        if (heading != null) {
            TextView h = title(c, heading, 20, t.textOn(t.theirs));
            h.setPadding(0, 0, 0, dp(c, 10));
            box.addView(h);
        }
        if (body != null) box.addView(body);
        d.setContentView(box);
        return d;
    }

    /** a card that rises from the bottom, fades in, and closes when slid down from anywhere on it */
    static Dialog slideCard(Context c, Theme t, String heading, View body) {
        Dialog d = new Dialog(c, R.style.Card);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        DragCard box = new DragCard(c, d);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 20), dp(c, 10), dp(c, 20), dp(c, 24));
        GradientDrawable g = new GradientDrawable();
        g.setColor(mix(t.theirs, t.panel, 0.25f));
        float r = dp(c, 28);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(g);
        View handle = new View(c);
        handle.setBackground(box(withAlpha(t.textOn(t.theirs), 0x40), dp(c, 2), 0, 0));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(c, 38), dp(c, 4));
        hl.gravity = Gravity.CENTER_HORIZONTAL; hl.bottomMargin = dp(c, 16);
        box.addView(handle, hl);
        if (heading != null) {
            TextView h = title(c, heading, 20, t.textOn(t.theirs));
            h.setPadding(dp(c, 2), 0, 0, dp(c, 14));
            box.addView(h);
        }
        if (body != null) box.addView(body);
        d.setContentView(box);
        d.setCanceledOnTouchOutside(true);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
        }
        return d;
    }

    /** follows a downward drag and closes its dialog when pulled far or flicked */
    static final class DragCard extends LinearLayout {
        private final Dialog dialog;
        private final int slop;
        private float downX, downY;
        private boolean dragging;
        private android.view.VelocityTracker vt;
        DragCard(Context c, Dialog d) { super(c); dialog = d; slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop(); }

        private boolean innerCanScrollUp(View v) {
            if (v instanceof ScrollView && v.canScrollVertically(-1)) return true;
            if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (innerCanScrollUp(((ViewGroup) v).getChildAt(i))) return true;
            return false;
        }

        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    downX = e.getRawX(); downY = e.getRawY(); dragging = false;
                    if (vt == null) vt = android.view.VelocityTracker.obtain(); else vt.clear();
                    vt.addMovement(e);
                    return false;
                case android.view.MotionEvent.ACTION_MOVE: {
                    float dy = e.getRawY() - downY, dx = e.getRawX() - downX;
                    if (dy > slop && dy > Math.abs(dx) * 1.2f && !innerCanScrollUp(this)) { dragging = true; downY = e.getRawY(); return true; }
                    return false;
                }
            }
            return false;
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (vt == null) vt = android.view.VelocityTracker.obtain();
            android.view.MotionEvent copy = android.view.MotionEvent.obtain(e);
            copy.setLocation(e.getRawX(), e.getRawY());
            vt.addMovement(copy); copy.recycle();
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN: downX = e.getRawX(); downY = e.getRawY(); return true;
                case android.view.MotionEvent.ACTION_MOVE: {
                    float dy = Math.max(0, e.getRawY() - downY);
                    if (!dragging && dy > slop) { dragging = true; downY = e.getRawY(); dy = 0; }
                    if (dragging) { setTranslationY(dy); setAlpha(1f - Math.min(0.6f, dy / Math.max(1, getHeight()))); }
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP: case android.view.MotionEvent.ACTION_CANCEL: {
                    float dy = getTranslationY();
                    vt.computeCurrentVelocity(1000);
                    boolean flick = vt.getYVelocity() > dp(getContext(), 900) && dy > dp(getContext(), 12);
                    if (dragging && (dy > getHeight() * 0.22f || flick)) {
                        animate().translationY(getHeight()).alpha(0f).setDuration(200).withEndAction(dialog::dismiss).start();
                    } else {
                        animate().translationY(0).alpha(1f).setDuration(180).start();
                    }
                    dragging = false;
                    return true;
                }
            }
            return true;
        }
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
        int fg = t.textOn(mix(t.theirs, t.panel, 0.25f));
        for (int i = 0; i < items.length; i++) {
            final int which = i;
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(c, 6), dp(c, 12), dp(c, 6), dp(c, 12));
            row.setBackground(press(new ColorDrawable(0), t.ink));
            if (icons != null && icons[i] != null) {
                ImageView ic = new ImageView(c);
                ic.setImageDrawable(new Icon(icons[i], fg, dp(c, 1.8f)));
                row.addView(ic, new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)));
            }
            TextView l = text(c, items[i], 16, fg);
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
        TextView a = title(c, initial(name), sizeDp * 0.4f, t.textOn(fill));
        a.setTypeface(comic(c));
        a.setGravity(Gravity.CENTER);
        a.setBackground(box(fill, dp(c, sizeDp / 2f), 0, 0));
        a.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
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
        int[] pool = {mix(t.bg, t.accent, 0.2f), mix(t.bg, t.accent, 0.3f), mix(t.theirs, t.accent, 0.15f), mix(t.bg, t.ink, 0.16f), mix(t.theirs, t.bg, 0.2f)};
        int h = key == null ? 0 : Math.abs(key.hashCode());
        return pool[h % pool.length];
    }

    static FrameLayout.LayoutParams frame(int w, int h, int gravity) { FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h); lp.gravity = gravity; return lp; }
    static LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); }
}
