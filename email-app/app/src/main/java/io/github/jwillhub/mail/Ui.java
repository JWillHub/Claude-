package io.github.jwillhub.mail;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/** The liquid glass look: black ground, frosted panels, Manrope, a blue-violet glow for what's selected. */
final class Ui {
    static final int INK = 0xFFEEF2FA;
    static final int DIM = 0x9EEEF2FA;     // about 62%
    static final int FAINT = 0x8CEEF2FA;   // about 55%
    static final int ACCENT = 0xFF7FB4FF;
    static final int LINE = 0x12FFFFFF;
    static final int GLOW_A = 0x8C78AAFF, GLOW_B = 0x73966EFF, GLOW = 0xFF6E96FF;
    static final int DANGER = 0xFFFF8A8A;

    private static final Map<Integer, Typeface> FONTS = new HashMap<>();

    static Typeface font(Context c, int weight) {
        Typeface t = FONTS.get(weight);
        if (t == null) {
            try {
                t = new Typeface.Builder(c.getAssets(), "manrope.ttf").setFontVariationSettings("'wght' " + weight).build();
            } catch (Exception e) { t = null; }
            if (t == null) t = Typeface.create(Typeface.DEFAULT, weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
            FONTS.put(weight, t);
        }
        return t;
    }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static TextView text(Context c, CharSequence s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(font(c, weight));
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0, 1.2f);
        return t;
    }

    static TextView line(Context c, CharSequence s, float sp, int color, int weight) {
        TextView t = text(c, s, sp, color, weight);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** frosted glass: a faint white fill, a thin light edge and a soft light along the top */
    static Drawable glass(Context c, float radiusDp) {
        float r = dp(c, radiusDp);
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(0x14FFFFFF);
        fill.setCornerRadius(r);
        fill.setStroke(Math.max(1, dp(c, 1)), 0x29FFFFFF);
        GradientDrawable shine = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x16FFFFFF, 0x00FFFFFF, 0x00FFFFFF});
        shine.setCornerRadius(r);
        return new LayerDrawable(new Drawable[]{fill, shine});
    }

    /** a quieter glass, used for the search bar and fields */
    static Drawable field(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x12FFFFFF);
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(Math.max(1, dp(c, 1)), 0x1AFFFFFF);
        return g;
    }

    /** the glowing blue-violet fill of the selected profile and the main button */
    static Drawable glow(Context c, float radiusDp) {
        float r = dp(c, radiusDp);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{GLOW_A, GLOW_B});
        g.setCornerRadius(r);
        g.setStroke(Math.max(1, dp(c, 1)), 0x40FFFFFF);
        GradientDrawable shine = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x40FFFFFF, 0x00FFFFFF, 0x00FFFFFF});
        shine.setCornerRadius(r);
        return new LayerDrawable(new Drawable[]{g, shine});
    }

    static void glowShadow(View v) {
        v.setElevation(dp(v.getContext(), 10));
        v.setOutlineSpotShadowColor(GLOW);
        v.setOutlineAmbientShadowColor(GLOW);
    }

    static Drawable pill(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    static Drawable circle(int fill, int stroke, int strokeW) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        if (strokeW > 0) g.setStroke(strokeW, stroke);
        return g;
    }

    static Drawable press(Drawable base) {
        return new RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), base, base == null ? new android.graphics.drawable.ColorDrawable(Color.WHITE) : null);
    }

    static TextView button(Context c, String label, boolean main) {
        TextView b = text(c, label, 15, main ? Color.WHITE : INK, 700);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 18), dp(c, 13), dp(c, 18), dp(c, 13));
        b.setBackground(press(main ? glow(c, 18) : glass(c, 18)));
        if (main) glowShadow(b);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    static EditText input(Context c, String hint, boolean secret) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextColor(INK);
        e.setHintTextColor(0x66EEF2FA);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setTypeface(font(c, 500));
        e.setBackground(field(c, 16));
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        e.setSingleLine(true);
        e.setInputType(secret ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD) : InputType.TYPE_CLASS_TEXT);
        return e;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lpw(float weight) { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight); }

    static LinearLayout.LayoutParams margins(Context c, LinearLayout.LayoutParams p, float l, float t, float r, float b) {
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    /** lays the screen out edge to edge, padding for the status bar, the nav bar and the keyboard */
    static void insets(View root) {
        root.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            android.graphics.Insets k = in.getInsets(WindowInsets.Type.ime());
            v.setPadding(s.left, s.top, s.right, Math.max(s.bottom, k.bottom));
            return WindowInsets.CONSUMED;
        });
    }

    static void edgeToEdge(Activity a) {
        a.getWindow().setDecorFitsSystemWindows(false);
    }

    static String initials(String name) {
        if (name == null) return "?";
        String n = name.trim().replaceAll("[\"'<>]", "");
        if (n.isEmpty()) return "?";
        String[] w = n.split("[\\s@._-]+");
        StringBuilder b = new StringBuilder();
        for (String x : w) {
            if (x.isEmpty()) continue;
            int cp = x.codePointAt(0);
            if (Character.isLetterOrDigit(cp)) b.appendCodePoint(Character.toUpperCase(cp));
            if (b.length() >= 2) break;
        }
        return b.length() == 0 ? "?" : b.toString();
    }

    static TextView avatar(Context c, String name, int sizeDp) {
        TextView a = text(c, initials(name), sizeDp * 0.36f, 0xFFDFE7FF, 600);
        a.setGravity(Gravity.CENTER);
        a.setBackground(circle(0x1AFFFFFF, 0x38FFFFFF, Math.max(1, dp(c, 1))));
        return a;
    }

    static void alert(Context c, String title, String msg) {
        new AlertDialog.Builder(c, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title).setMessage(msg).setPositiveButton("OK", null).show();
    }

    static void confirm(Context c, String title, String msg, String yes, Runnable r) {
        new AlertDialog.Builder(c, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title).setMessage(msg)
                .setPositiveButton(yes, (d, w) -> r.run())
                .setNegativeButton("Cancel", null).show();
    }

    /** a round glass button holding a drawn icon */
    static View iconButton(Context c, Icon.Kind kind, int sizeDp) {
        Icon i = new Icon(c, kind);
        i.setBackground(press(glass(c, sizeDp / 2f)));
        int p = dp(c, sizeDp * 0.27f);
        i.setPadding(p, p, p, p);
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        i.setClickable(true);
        i.setFocusable(true);
        return i;
    }
}
