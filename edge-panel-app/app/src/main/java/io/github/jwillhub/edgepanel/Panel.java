package io.github.jwillhub.edgepanel;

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
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/** The frosted glass panel: Apps, People and Tools. */
final class Panel {
    private static final String[] TABS = {"Apps", "People", "Tools"};
    private final EdgeService s;
    private final Runnable onGone;
    private Context c;
    private Dialog d;
    private FrameLayout body;
    private final TextView[] tabViews = new TextView[3];
    private int tab = 0, accent;
    private boolean closing;

    Panel(EdgeService s, Runnable onGone) { this.s = s; this.onGone = onGone; }

    private int dp(float v) { return Ui.dp(c, v); }

    void show() {
        c = new ContextThemeWrapper(s, R.style.Panel);
        accent = Prefs.color(s);
        boolean right = Prefs.right(s);
        WindowManager wm = s.getSystemService(WindowManager.class);
        boolean blur = wm.isCrossWindowBlurEnabled();
        Rect b = wm.getCurrentWindowMetrics().getBounds();
        int width = Math.min(dp(272), Math.round(b.width() * 0.74f));

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(14));
        Ui.clipRound(root, dp(30));
        root.addView(tabs());
        body = new SwipeFrame(c);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, 0, 1);
        bl.topMargin = dp(14);
        root.addView(body, bl);
        TextView edit = Ui.text(c, "Edit", 13, 600, Ui.MUTED);
        edit.setPadding(0, dp(12), 0, dp(4));
        Ui.center(edit);
        edit.setOnClickListener(v -> { close(); Tools.go(s, new Intent(s, MainActivity.class)); });
        root.addView(edit, new LinearLayout.LayoutParams(-1, -2));
        setTab(0);

        // as tall as the Apps page needs (other tabs scroll), centered on the handle
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int H = b.height();
        int height = Math.max(dp(430), Math.min(root.getMeasuredHeight() + dp(6), Math.round(H * 0.78f)));
        int center = Math.round(H * Prefs.pos(s) / 100f);
        int top = Math.max(Math.round(H * 0.06f), Math.min(H - height - Math.round(H * 0.09f), center - height / 2));

        d = new Dialog(c, R.style.Panel);
        Window w = d.getWindow();
        w.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        d.setContentView(root, new ViewGroup.LayoutParams(width, height));
        w.setBackgroundDrawable(Ui.glass(c, dp(30), blur));
        w.setLayout(width, height);
        WindowManager.LayoutParams a = w.getAttributes();
        a.gravity = Gravity.TOP | (right ? Gravity.RIGHT : Gravity.LEFT);
        a.x = dp(10); a.y = top;
        a.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        a.dimAmount = 0.35f;
        a.windowAnimations = right ? R.style.FromRight : R.style.FromLeft;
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

    void close() {
        if (closing) return;
        closing = true;
        try { if (d != null && d.isShowing()) d.dismiss(); else onGone.run(); } catch (Exception e) { onGone.run(); }
    }

    void refresh() { accent = Prefs.color(s); setTab(tab); }

    // ---------- tabs ----------
    private View tabs() {
        LinearLayout row = new LinearLayout(c);
        row.setPadding(dp(3), dp(3), dp(3), dp(3));
        row.setBackground(Ui.round(0x40000000, dp(14), 0, 0));
        for (int i = 0; i < 3; i++) {
            final int n = i;
            TextView t = Ui.text(c, TABS[i], 13, 600, Ui.SOFT);
            t.setPadding(0, dp(8), 0, dp(8));
            Ui.center(t);
            t.setOnClickListener(v -> setTab(n));
            tabViews[i] = t;
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return row;
    }

    private void setTab(int n) {
        tab = (n + 3) % 3;
        for (int i = 0; i < 3; i++) {
            boolean on = i == tab;
            tabViews[i].setTextColor(on ? 0xFFFFFFFF : Ui.SOFT);
            tabViews[i].setBackground(on ? Ui.round(0x2EFFFFFF, dp(11), 0, 0) : null);
            tabViews[i].setSelected(on);
        }
        body.removeAllViews();
        body.addView(tab == 0 ? overview() : tab == 1 ? peoplePage() : toolsPage(), new FrameLayout.LayoutParams(-1, -1));
    }

    // ---------- Apps tab: apps, a row of people and four tools ----------
    private View overview() {
        LinearLayout col = column();
        List<String> apps = Prefs.apps(s);
        if (apps.isEmpty()) {
            TextView t = Ui.pill(c, "Pick your apps", false, accent);
            t.setOnClickListener(v -> { close(); Tools.go(s, new Intent(s, AppPickerActivity.class)); });
            col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        } else col.addView(appGrid(apps));

        col.addView(label("People"), gap(16));
        LinearLayout people = new LinearLayout(c);
        people.setGravity(Gravity.CENTER_VERTICAL);
        List<Prefs.Person> pp = Prefs.people(s);
        int shown = Math.min(pp.size(), 4);
        for (int i = 0; i < shown; i++) {
            Prefs.Person p = pp.get(i);
            View a = avatar(p, 44);
            a.setOnClickListener(v -> { close(); Tools.call(s, p.number); });
            a.setOnLongClickListener(v -> { close(); Tools.text(s, p.number); return true; });
            a.setContentDescription("Call " + p.name + ". Hold to text.");
            people.addView(a, sized(44, i == 0 ? 0 : 10));
        }
        if (shown < 4) {
            TextView plus = Ui.text(c, "+", 18, 300, Ui.SOFT);
            plus.setLineSpacing(0, 1f); plus.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
            g.setStroke(dp(1), 0x66FFFFFF, dp(4), dp(3));
            plus.setBackground(g);
            plus.setContentDescription("Add a person");
            plus.setOnClickListener(v -> addPerson());
            people.addView(plus, sized(44, shown == 0 ? 0 : 10));
        }
        col.addView(people, gap(10));
        if (!pp.isEmpty()) col.addView(hint("Tap to call. Hold to text."), gap(8));

        col.addView(label("Quick tools"), gap(16));
        List<String> tools = Prefs.tools(s);
        col.addView(toolGrid(tools.subList(0, Math.min(4, tools.size())), 40), gap(10));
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
                if (i > 0) rl.topMargin = dp(14);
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
            TextView t = Ui.text(c, name, 12, 400, Ui.LABEL);
            t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); t.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2); tl.topMargin = dp(6);
            cell.addView(t, tl);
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

    // ---------- People tab ----------
    private View peoplePage() {
        LinearLayout col = column();
        List<Prefs.Person> pp = Prefs.people(s);
        if (pp.isEmpty()) col.addView(hint("Add the people you call or text the most."), gap(4));
        for (Prefs.Person p : pp) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(avatar(p, 40), sized(40, 0));
            LinearLayout names = new LinearLayout(c);
            names.setOrientation(LinearLayout.VERTICAL);
            TextView n = Ui.text(c, p.name, 14, 600, Ui.INK); n.setSingleLine(true); n.setEllipsize(TextUtils.TruncateAt.END);
            names.addView(n);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1); nl.leftMargin = dp(10);
            row.addView(names, nl);
            TextView call = small("Call"), text = small("Text");
            call.setOnClickListener(v -> { close(); Tools.call(s, p.number); });
            text.setOnClickListener(v -> { close(); Tools.text(s, p.number); });
            row.addView(call);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2); tl.leftMargin = dp(6);
            row.addView(text, tl);
            col.addView(row, gap(col.getChildCount() == 0 ? 0 : 12));
        }
        TextView add = Ui.pill(c, "Add a person", false, accent);
        add.setOnClickListener(v -> addPerson());
        col.addView(add, gap(18));
        return scroll(col);
    }

    private TextView small(String s) {
        TextView t = Ui.text(c, s, 12, 600, Ui.LABEL);
        t.setPadding(dp(10), dp(7), dp(10), dp(7));
        Ui.center(t);
        t.setBackground(Ui.round(0x1AFFFFFF, dp(12), 0x26FFFFFF, dp(1)));
        return t;
    }

    // ---------- Tools tab ----------
    private View toolsPage() {
        LinearLayout col = column();
        col.addView(toolGrid(Prefs.tools(s), 56));
        col.addView(hint("Tap Edit to choose which tools show. The first four also show on the Apps page."), gap(14));
        return scroll(col);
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
            t.setOnClickListener(v -> { if (Tools.run(s, tool, this::close)) setTab(tab); });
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
            TextView t = Ui.text(c, initial, size > 40 ? 15 : 14, 600, Ui.INK);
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

    private LinearLayout.LayoutParams sized(int size, int left) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(size), dp(size));
        l.leftMargin = dp(left);
        return l;
    }

    /** lets a sideways swipe on the panel move between the tabs */
    private final class SwipeFrame extends FrameLayout {
        private final GestureDetector g;
        SwipeFrame(Context ctx) {
            super(ctx);
            g = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                    if (a == null || Math.abs(vx) < 700 || Math.abs(vx) < Math.abs(vy) * 1.5f) return false;
                    if (Math.abs(b.getX() - a.getX()) < dp(50)) return false;
                    final int next = tab + (vx < 0 ? 1 : -1);
                    post(() -> setTab(next));
                    return true;
                }
            });
        }
        @Override public boolean dispatchTouchEvent(MotionEvent e) { g.onTouchEvent(e); return super.dispatchTouchEvent(e); }
    }
}
