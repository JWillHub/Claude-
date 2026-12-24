package io.github.jwillhub.edgepanel;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/** The frosted glass panel: Apps, People and Tools. */
final class Panel {
    private final EdgeService s;
    private final Runnable onGone;
    private Context c;
    private Dialog d;
    private FrameLayout body;
    private int accent, inner;
    private boolean closing, dragged, right;
    private int width, restX;
    private WindowManager.LayoutParams a;
    private ValueAnimator anim;

    Panel(EdgeService s, Runnable onGone) { this.s = s; this.onGone = onGone; }

    private int dp(float v) { return Ui.dp(c, v); }

    void show(boolean dragged) {
        this.dragged = dragged;
        c = new ContextThemeWrapper(s, R.style.Panel);
        accent = Prefs.color(s);
        right = Prefs.right(s);
        WindowManager wm = s.getSystemService(WindowManager.class);
        boolean blur = wm.isCrossWindowBlurEnabled();
        Rect b = wm.getCurrentWindowMetrics().getBounds();
        width = Math.min(dp(272), Math.round(b.width() * 0.74f));

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(14));
        Ui.clipRound(root, dp(30));
        inner = width - dp(32);
        body = new FrameLayout(c);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView edit = Ui.text(c, "Edit", 13, 600, Ui.MUTED);
        edit.setPadding(0, dp(12), 0, dp(4));
        Ui.center(edit);
        edit.setOnClickListener(v -> { close(); Tools.go(s, new Intent(s, MainActivity.class)); });
        root.addView(edit, new LinearLayout.LayoutParams(-1, -2));
        fill();

        // as tall as its apps, people and tools need (it scrolls past 78% of the screen), centered on the handle
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int H = b.height();
        int height = Math.max(dp(220), Math.min(root.getMeasuredHeight() + dp(6), Math.round(H * 0.78f)));
        int center = Math.round(H * Prefs.pos(s) / 100f);
        int top = Math.max(Math.round(H * 0.06f), Math.min(H - height - Math.round(H * 0.09f), center - height / 2));

        d = new Dialog(c, R.style.Panel);
        Window w = d.getWindow();
        w.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        d.setContentView(root, new ViewGroup.LayoutParams(width, height));
        w.setBackgroundDrawable(Ui.glass(c, dp(30), blur));
        w.setLayout(width, height);
        a = w.getAttributes();
        a.gravity = Gravity.TOP | (right ? Gravity.RIGHT : Gravity.LEFT);
        restX = dp(10);
        a.x = dragged ? -width : restX; a.y = top;
        a.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        a.dimAmount = 0.35f;
        a.windowAnimations = dragged ? 0 : slide();
        if (dragged) a.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        a.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        a.setTitle("Glass Edge panel");
        if (blur) {
            a.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            a.setBlurBehindRadius(dp(6));
            w.setBackgroundBlurRadius(dp(26));
        }
        w.setAttributes(a);
        d.setCanceledOnTouchOutside(true);
        d.setOnDismissListener(x -> onGone.run());
        d.show();
    }

    private int slide() { return right ? R.style.FromRight : R.style.FromLeft; }

    /** follows the finger: px is how far it has come in from the edge */
    void drag(float px) {
        if (d == null || closing) return;
        if (anim != null) anim.cancel();
        place(Math.min(restX, Math.round(-width + px * 1.15f)));
    }

    /** on release: open fully if pulled far or fast enough, else slide back and close */
    void settle(float px, float velocity) {
        if (d == null || closing) return;
        boolean open = velocity > 600 || px > width * 0.2f;
        android.util.Log.i("Edge", "pull " + Math.round(px) + "px at " + Math.round(velocity) + "px/s, " + (open ? "open" : "back"));
        int from = a.x, to = open ? restX : -width;
        anim = ValueAnimator.ofInt(from, to);
        anim.setDuration(open ? 200 : 160);
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(v -> place((Integer) v.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator x) {
                if (closing) return;
                if (open) {
                    // from here on it closes with the usual slide
                    a.flags &= ~WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
                    a.windowAnimations = slide();
                    place(restX);
                } else close();
            }
        });
        anim.start();
    }

    private void place(int x) {
        try { a.x = x; d.getWindow().setAttributes(a); } catch (Exception ignored) { }
    }

    void close() {
        if (closing) return;
        closing = true;
        try { if (d != null && d.isShowing()) d.dismiss(); else onGone.run(); } catch (Exception e) { onGone.run(); }
    }

    void refresh() { accent = Prefs.color(s); fill(); }

    private void fill() {
        body.removeAllViews();
        body.addView(overview(), new FrameLayout.LayoutParams(-1, -1));
    }

    // ---------- one view: apps, people, quick tools ----------
    private View overview() {
        LinearLayout col = column();
        List<String> apps = Prefs.apps(s);
        if (apps.isEmpty()) {
            TextView t = Ui.pill(c, "Pick your apps", false, accent);
            t.setOnClickListener(v -> { close(); Tools.go(s, new Intent(s, AppPickerActivity.class)); });
            col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        } else col.addView(appGrid(apps));

        col.addView(label("People"), gap(18));
        col.addView(peopleGrid(), gap(10));

        col.addView(label("Quick tools"), gap(18));
        col.addView(toolGrid(Prefs.tools(s), 40), gap(10));
        return scroll(col);
    }

    private View appGrid(List<String> apps) {
        PackageManager pm = s.getPackageManager();
        LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < apps.size(); i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(c);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) rl.topMargin = dp(12);
                grid.addView(row, rl);
            }
            String pkg = apps.get(i);
            LinearLayout cell = new LinearLayout(c);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView icon = new ImageView(c);
            CharSequence name = pkg;
            try {
                Drawable dr = pm.getApplicationIcon(pkg);
                icon.setImageDrawable(dr);
                name = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            } catch (Exception ignored) { }
            cell.addView(icon, new LinearLayout.LayoutParams(dp(50), dp(50)));
            cell.setContentDescription(name);
            ripple(cell, 16);
            cell.setOnClickListener(v -> {
                Intent go = pm.getLaunchIntentForPackage(pkg);
                close();
                if (go != null) Tools.go(s, go);
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
        }
        // keep the last row's icons in their columns
        if (row != null) for (int k = row.getChildCount(); k < 3; k++) row.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1));
        return grid;
    }

    private View toolGrid(List<String> tools, int height) {
        LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < tools.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(c);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) rl.topMargin = dp(8);
                grid.addView(row, rl);
            }
            String tool = tools.get(i);
            boolean on = tool.equals("flash") && Tools.torchOn;
            TextView t = Ui.pill(c, Prefs.toolName(tool), on, accent);
            if (on) { t.setElevation(dp(6)); t.setOutlineAmbientShadowColor(accent); t.setOutlineSpotShadowColor(accent); }
            ripple(t, 14);
            t.setOnClickListener(v -> { if (Tools.run(s, tool, this::close)) fill(); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(height), 1);
            if (i % 2 == 1) l.leftMargin = dp(8);
            row.addView(t, l);
        }
        if (row != null && tools.size() % 2 == 1) {
            // an empty cell with the same gap, so a lone last tool is exactly as wide as the one above it
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, 1, 1);
            l.leftMargin = dp(8);
            row.addView(new View(c), l);
        }
        return grid;
    }

    /**
     * People as circles that share the row evenly: four fill it, a fifth makes them all a bit
     * smaller, and a sixth starts a new row. Fewer than four keep the four-across size.
     */
    private View peopleGrid() {
        List<Prefs.Person> pp = Prefs.people(s);
        if (pp.isEmpty()) {
            TextView plus = Ui.text(c, "+", 18, 300, Ui.SOFT);
            plus.setLineSpacing(0, 1f); plus.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
            g.setStroke(dp(1), 0x66FFFFFF, dp(4), dp(3));
            plus.setBackground(g);
            plus.setContentDescription("Add a person");
            plus.setOnClickListener(v -> addPerson());
            LinearLayout one = new LinearLayout(c);
            one.addView(plus, new LinearLayout.LayoutParams(dp(48), dp(48)));
            return one;
        }
        int across = pp.size() <= 4 ? 4 : 5, gapPx = dp(10);
        int size = (inner - gapPx * (across - 1)) / across;
        LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < pp.size(); i++) {
            if (i % across == 0) {
                row = new LinearLayout(c);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) rl.topMargin = gapPx;
                grid.addView(row, rl);
            }
            Prefs.Person p = pp.get(i);
            View a = avatar(p, size);
            a.setOnClickListener(v -> { close(); Tools.call(s, p.number); });
            a.setOnLongClickListener(v -> { close(); Tools.text(s, p.number); return true; });
            a.setContentDescription("Call " + p.name + ". Hold to text.");
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(size, size);
            if (i % across > 0) l.leftMargin = gapPx;
            row.addView(a, l);
        }
        return grid;
    }

    // ---------- bits ----------
    private void addPerson() { close(); Tools.go(s, new Intent(s, MainActivity.class).putExtra("show", "add")); }

    private View avatar(Prefs.Person p, int size) {
        Bitmap bm = null;
        if (p.photo != null && new File(p.photo).exists()) bm = BitmapFactory.decodeFile(p.photo);
        View v;
        if (bm != null) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(bm);
            v = iv;
        } else {
            String initial = p.name == null || p.name.isEmpty() ? "?" : p.name.substring(0, 1).toUpperCase();
            TextView t = Ui.text(c, initial, 15, 600, Ui.INK);
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(dp(13), size * 0.34f));
            Ui.center(t);
            v = t;
        }
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
        g.setColor(0x1FFFFFFF); g.setStroke(dp(1), 0x40FFFFFF);
        v.setBackground(g);
        Ui.clipOval(v);
        return v;
    }

    private void ripple(View v, int radius) {
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, Ui.round(0xFFFFFFFF, dp(radius), 0, 0)));
        v.setClickable(true);
    }

    private LinearLayout column() {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    private ScrollView scroll(View v) {
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(v, new FrameLayout.LayoutParams(-1, -2));
        return sv;
    }

    private TextView label(String s) { return Ui.text(c, s, 12, 600, Ui.MUTED); }

    private TextView hint(String s) { return Ui.text(c, s, 12, 400, Ui.MUTED); }

    private LinearLayout.LayoutParams gap(int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(top);
        return l;
    }
}
