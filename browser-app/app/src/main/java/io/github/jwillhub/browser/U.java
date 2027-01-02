package io.github.jwillhub.browser;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;

/** Small helpers shared by both looks: sizes, fonts, rounded backgrounds, icons. */
final class U {
    static float D = 3f;
    private static final HashMap<Integer, Typeface> fonts = new HashMap<>();

    static int dp(float v) { return Math.round(v * D); }

    static Typeface font(Context c, int weight) {
        Typeface t = fonts.get(weight);
        if (t == null) {
            try {
                t = new Typeface.Builder(c.getAssets(), "font.ttf").setFontVariationSettings("'wght' " + weight).build();
            } catch (Exception e) { t = Typeface.create(Typeface.DEFAULT, weight, false); }
            fonts.put(weight, t);
        }
        return t;
    }

    static GradientDrawable round(int fill, float radiusDp, int stroke, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(Math.max(1, dp(strokeDp)), stroke);
        return g;
    }

    static TextView text(Context c, String s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(font(c, weight));
        t.setIncludeFontPadding(false);
        return t;
    }

    static EditText field(Context c, float sp, int color, int hintColor, String hint) {
        EditText e = new EditText(c);
        e.setBackground(null);
        e.setPadding(0, 0, 0, 0);
        e.setSingleLine(true);
        e.setEllipsize(TextUtils.TruncateAt.END);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        e.setTextColor(color);
        e.setHintTextColor(hintColor);
        e.setHint(hint);
        e.setTypeface(font(c, 500));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        e.setSelectAllOnFocus(true);
        e.setContentDescription("Address");
        e.setGravity(Gravity.CENTER_VERTICAL);
        return e;
    }

    static void keyboard(View v, boolean show) {
        InputMethodManager m = (InputMethodManager) v.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (show) { v.requestFocus(); m.showSoftInput(v, 0); }
        else { m.hideSoftInputFromWindow(v.getWindowToken(), 0); v.clearFocus(); }
    }

    static FrameLayout.LayoutParams fl(int w, int h, int gravity) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h);
        p.gravity = gravity;
        return p;
    }

    static LinearLayout.LayoutParams ll(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    static LinearLayout.LayoutParams ll(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** Fades a view in or out (and out of the way when hidden). */
    static void fade(View v, boolean show) {
        v.animate().cancel();
        if (show) {
            if (v.getVisibility() != View.VISIBLE) { v.setAlpha(0f); v.setVisibility(View.VISIBLE); }
            v.animate().alpha(1f).setDuration(220).start();
        } else if (v.getVisibility() == View.VISIBLE) {
            v.animate().alpha(0f).setDuration(180).withEndAction(() -> v.setVisibility(View.GONE)).start();
        }
    }

    /** Counts each text view from its number to the target number. */
    static void countTo(TextView[] views, int[] from, int[] to, long delay) {
        for (int i = 0; i < views.length; i++) views[i].setText(String.valueOf(from[i]));
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setStartDelay(delay);
        a.setDuration(900);
        a.addUpdateListener(x -> {
            float k = (float) x.getAnimatedValue();
            for (int i = 0; i < views.length; i++) views[i].setText(String.valueOf(Math.round(from[i] + (to[i] - from[i]) * k)));
        });
        a.start();
    }

    static String domain(String url) {
        if (url == null || url.isEmpty()) return "";
        String h = android.net.Uri.parse(url).getHost();
        if (h == null) return url;
        return h.startsWith("www.") ? h.substring(4) : h;
    }

    /** Line icons drawn on a 24 by 24 grid, the same shapes as the mockups. */
    static final class Icon extends View {
        final String name;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path;

        Icon(Context c, String name, int color) {
            super(c);
            this.name = name;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(1.8f);
            p.setColor(color);
            path = path(name);
        }

        void color(int c) { p.setColor(c); invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight()) / 24f;
            c.save();
            c.translate((getWidth() - 24 * s) / 2f, (getHeight() - 24 * s) / 2f);
            c.scale(s, s);
            c.drawPath(path, p);
            c.restore();
        }

        static Path path(String n) {
            Path p = new Path();
            switch (n) {
                case "search": p.addCircle(11, 11, 7, Path.Direction.CW); p.moveTo(20, 20); p.lineTo(15.8f, 15.8f); break;
                case "plus": p.moveTo(12, 5); p.lineTo(12, 19); p.moveTo(5, 12); p.lineTo(19, 12); break;
                case "x": p.moveTo(6, 6); p.lineTo(18, 18); p.moveTo(18, 6); p.lineTo(6, 18); break;
                case "check": p.moveTo(5, 12.5f); p.lineTo(9.5f, 17); p.lineTo(19, 7); break;
                case "lock":
                    p.addRoundRect(new RectF(5.5f, 11, 18.5f, 20), 2, 2, Path.Direction.CW);
                    p.moveTo(8.5f, 11); p.lineTo(8.5f, 8); p.arcTo(new RectF(8.5f, 4.5f, 15.5f, 11.5f), 180, 180); p.lineTo(15.5f, 11);
                    break;
                case "shield":
                    p.moveTo(12, 3); p.lineTo(19, 6); p.lineTo(19, 12);
                    p.cubicTo(19, 16.4f, 16, 19.6f, 12, 21); p.cubicTo(8, 19.6f, 5, 16.4f, 5, 12);
                    p.lineTo(5, 6); p.close();
                    break;
                case "flame":
                    p.moveTo(12, 3); p.cubicTo(12.8f, 6, 17, 8.2f, 17, 13);
                    p.arcTo(new RectF(7, 8, 17, 18), 0, 180);
                    p.cubicTo(7, 10.6f, 8.2f, 9, 9.4f, 7.8f);
                    p.cubicTo(9.7f, 9.8f, 10.7f, 11, 12, 11.2f);
                    p.cubicTo(11.1f, 8.2f, 12, 5.4f, 12, 3); p.close();
                    break;
                case "back": p.moveTo(15, 5); p.lineTo(8, 12); p.lineTo(15, 19); break;
            }
            return p;
        }
    }

    /** A tab counter: the number in a small rounded square. */
    static TextView counter(Context c, int color) {
        TextView t = text(c, "0", 12, color, 700);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(0, 7, color, 1.8f));
        return t;
    }
}
