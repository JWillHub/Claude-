package io.github.jwillhub.edgepanel;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/** Small helpers so every screen shares the same glass look and Manrope type. */
final class Ui {
    static final int INK = 0xFFEEF1F7, SOFT = 0xFFB9C1D2, MUTED = 0xFF9FA8BB, LABEL = 0xFFDFE4EE;
    private static final Map<Integer, Typeface> FONTS = new HashMap<>();

    static Typeface font(Context c, int weight) {
        Typeface t = FONTS.get(weight);
        if (t == null) {
            try {
                t = new Typeface.Builder(c.getAssets(), "manrope.ttf").setFontVariationSettings("'wght' " + weight).build();
            } catch (Exception e) { t = null; }
            if (t == null) t = Typeface.create(Typeface.SANS_SERIF, weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
            FONTS.put(weight, t);
        }
        return t;
    }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static TextView text(Context c, CharSequence s, float sp, int weight, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTypeface(font(c, weight)); t.setTextColor(color);
        t.setIncludeFontPadding(false); t.setLineSpacing(0, 1.15f);
        return t;
    }

    static GradientDrawable round(int color, float radius, int stroke, int strokeWidth) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(radius);
        if (strokeWidth > 0) g.setStroke(strokeWidth, stroke);
        return g;
    }

    /** the frosted glass: light sheen over a dark tint, so white text reads over any app */
    static GradientDrawable glass(Context c, float radius, boolean blurOn) {
        int[] cols = blurOn ? new int[]{0xA6323A52, 0x9E10131C} : new int[]{0xF22A3046, 0xF20E1018};
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, cols);
        g.setCornerRadius(radius);
        g.setStroke(dp(c, 1), 0x38FFFFFF);
        return g;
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

    static int withAlpha(int color, int alpha) { return (color & 0x00FFFFFF) | (alpha << 24); }

    /**
     * Centers a one-line label in its pill or circle, both ways. Manrope's line box sits a little
     * above its letters, so the text is nudged up by a small part of its size to look centered.
     * Call it after setting padding.
     */
    static void center(TextView t) {
        t.setLineSpacing(0, 1f);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        int n = Math.round(t.getTextSize() * 0.068f);
        int top = t.getPaddingTop(), bottom = t.getPaddingBottom();
        if (top >= n) t.setPadding(t.getPaddingLeft(), top - n, t.getPaddingRight(), bottom + n);
        else t.setPadding(t.getPaddingLeft(), top, t.getPaddingRight(), bottom + 2 * n);
    }

    static TextView pill(Context c, String s, boolean on, int accent) {
        TextView t = text(c, s, 13, 600, on ? 0xFFFFFFFF : LABEL);
        int p = dp(c, 10);
        t.setPadding(p + dp(c, 4), p, p + dp(c, 4), p);
        t.setSingleLine(true);
        center(t);
        t.setBackground(on ? round(withAlpha(accent, 0x47), dp(c, 14), withAlpha(accent, 0x99), dp(c, 1))
                : round(0x14FFFFFF, dp(c, 14), 0x1FFFFFFF, dp(c, 1)));
        return t;
    }
}
