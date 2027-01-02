package io.github.jwillhub.browser;

import android.app.Activity;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Look 5, Shade: the address bar in the middle, tab cards under it, and a shade pulled down from the top that wipes. */
final class ShadeLook implements MainActivity.Look, Browser.Ui {
    static final int SKY = 0xFFD9E7F0, INK = 0xFF0F1A22, MUTED = 0xFF7D8A94, PINK = 0xFFE0336B, WHITE = 0xFFFFFFFF;
    static final int SHADE_INK = 0xFFE8F1F6, SHADE_MUTED = 0xFF9FB2BF;
    static final int BAND = 30;

    final Activity a;
    final FrameLayout root, band, web, home, dim, flash;
    final LinearLayout shade, strip, bar;
    final HorizontalScrollView stripScroll;
    final View progress;
    final EditText search, addr;
    final TextView count, shield;
    final TextView[] rowCount = new TextView[4];
    final boolean[] on = {true, true, true, true};
    final FrameLayout wipeBtn;
    final U.Icon flame, check;
    final Browser b;
    final Handler h = new Handler(Looper.getMainLooper());
    boolean browsing, open, busy;
    int top, bottom, ime;

    ShadeLook(Activity a, FrameLayout root) {
        this.a = a;
        this.root = root;
        root.setBackgroundColor(SKY);

        web = new FrameLayout(a);
        web.setBackgroundColor(WHITE);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        progress = new View(a);
        progress.setBackgroundColor(PINK);
        progress.setPivotX(0);
        web.addView(progress, U.fl(-1, U.dp(2), Gravity.TOP));
        b = new Browser(a, web, this);

        // The band at the top holds the handle: tap it or pull it down to bring the shade down.
        band = new FrameLayout(a);
        band.setBackgroundColor(SKY);
        View grab = new View(a);
        grab.setBackground(U.round(0x4D0F1A22, 3, 0, 0));
        band.addView(grab, grabParams());
        band.setContentDescription("Shade");
        band.setClickable(true);
        root.addView(band, U.fl(-1, U.dp(BAND), Gravity.TOP));

        // New tab page.
        home = new FrameLayout(a);
        root.addView(home, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout mid = U.col(a);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        mid.setPadding(U.dp(18), 0, U.dp(18), U.dp(40));
        home.addView(mid, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout sb = U.row(a);
        sb.setBackground(U.round(WHITE, 20, 0, 0));
        sb.setElevation(U.dp(3));
        sb.setPadding(U.dp(18), 0, U.dp(18), 0);
        sb.addView(new U.Icon(a, "search", MUTED), U.ll(U.dp(22), U.dp(22)));
        search = U.field(a, 17, INK, MUTED, "Search or enter address");
        LinearLayout.LayoutParams sfp = U.ll(0, -1, 1);
        sfp.leftMargin = U.dp(12);
        sb.addView(search, sfp);
        sb.setOnClickListener(v -> U.keyboard(search, true));
        mid.addView(sb, U.ll(-1, U.dp(60)));
        go(search, true);
        stripScroll = new HorizontalScrollView(a);
        stripScroll.setHorizontalScrollBarEnabled(false);
        stripScroll.setClipToPadding(false);
        stripScroll.setClipChildren(false);
        strip = U.row(a);
        strip.setPadding(0, U.dp(4), 0, U.dp(12));
        stripScroll.addView(strip, new FrameLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams stp = U.ll(-1, -2);
        stp.topMargin = U.dp(22);
        mid.addView(stripScroll, stp);

        // Browsing: a white bar floats at the bottom of the page.
        bar = U.row(a);
        bar.setBackground(U.round(WHITE, 20, 0, 0));
        bar.setElevation(U.dp(6));
        bar.setPadding(U.dp(8), 0, U.dp(16), 0);
        count = U.counter(a, INK);
        FrameLayout cb = new FrameLayout(a);
        cb.addView(count, U.fl(U.dp(24), U.dp(24), Gravity.CENTER));
        cb.setContentDescription("Tabs");
        cb.setOnClickListener(v -> showHome());
        bar.addView(cb, U.ll(U.dp(44), U.dp(44)));
        LinearLayout.LayoutParams lp = U.ll(U.dp(18), U.dp(18));
        lp.setMargins(U.dp(4), 0, U.dp(10), 0);
        bar.addView(new U.Icon(a, "lock", INK), lp);
        addr = U.field(a, 17, INK, MUTED, "Search or enter address");
        bar.addView(addr, U.ll(0, -1, 1));
        go(addr, false);
        bar.addView(new U.Icon(a, "shield", PINK), U.ll(U.dp(16), U.dp(16)));
        shield = U.text(a, "0", 14, PINK, 500);
        shield.setPadding(U.dp(4), 0, 0, 0);
        bar.addView(shield);
        bar.setVisibility(View.GONE);
        root.addView(bar, U.fl(-1, U.dp(58), Gravity.BOTTOM));

        // The shade.
        dim = new FrameLayout(a);
        dim.setBackgroundColor(0x590F1A22);
        dim.setAlpha(0f);
        dim.setVisibility(View.GONE);
        dim.setOnClickListener(v -> close());
        root.addView(dim, new FrameLayout.LayoutParams(-1, -1));

        shade = U.col(a);
        GradientDrawable sg = new GradientDrawable();
        sg.setColor(INK);
        float r = U.dp(34);
        sg.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        shade.setBackground(sg);
        shade.setElevation(U.dp(16));
        shade.setClickable(true);
        String[] names = {"Tabs", "History", "Cookies", "Site data"};
        for (int i = 0; i < 4; i++) {
            int idx = i;
            LinearLayout row = U.row(a);
            row.setPadding(0, U.dp(13), 0, U.dp(13));
            FrameLayout box = new FrameLayout(a);
            U.Icon c = new U.Icon(a, "check", WHITE);
            box.addView(c, U.fl(U.dp(16), U.dp(16), Gravity.CENTER));
            row.addView(box, U.ll(U.dp(24), U.dp(24)));
            TextView l = U.text(a, names[i], 17, SHADE_INK, 400);
            LinearLayout.LayoutParams tp = U.ll(0, -2, 1);
            tp.leftMargin = U.dp(14);
            row.addView(l, tp);
            rowCount[i] = U.text(a, "0", 17, SHADE_MUTED, 500);
            row.addView(rowCount[i]);
            row.setContentDescription(names[i]);
            Runnable paint = () -> {
                box.setBackground(on[idx] ? U.round(PINK, 8, 0, 0) : U.round(0, 8, 0x4DFFFFFF, 1.5f));
                c.setVisibility(on[idx] ? View.VISIBLE : View.INVISIBLE);
                l.setAlpha(on[idx] ? 1f : 0.55f);
            };
            paint.run();
            row.setOnClickListener(v -> { if (!busy) { on[idx] = !on[idx]; paint.run(); } });
            shade.addView(row, U.ll(-1, -2));
            View line = new View(a);
            line.setBackgroundColor(0x14FFFFFF);
            shade.addView(line, U.ll(-1, 1));
        }
        FrameLayout halo = new FrameLayout(a);
        GradientDrawable hg = new GradientDrawable();
        hg.setShape(GradientDrawable.OVAL);
        hg.setColor(0x2EE0336B);
        halo.setBackground(hg);
        wipeBtn = new FrameLayout(a);
        GradientDrawable wg = new GradientDrawable();
        wg.setShape(GradientDrawable.OVAL);
        wg.setColor(PINK);
        wipeBtn.setBackground(wg);
        wipeBtn.setContentDescription("Wipe");
        flame = new U.Icon(a, "flame", WHITE);
        check = new U.Icon(a, "check", WHITE);
        check.setVisibility(View.INVISIBLE);
        wipeBtn.addView(flame, U.fl(U.dp(34), U.dp(34), Gravity.CENTER));
        wipeBtn.addView(check, U.fl(U.dp(40), U.dp(40), Gravity.CENTER));
        wipeBtn.setOnClickListener(v -> wipe());
        halo.addView(wipeBtn, U.fl(U.dp(92), U.dp(92), Gravity.CENTER));
        LinearLayout.LayoutParams hp = U.ll(U.dp(112), U.dp(112));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.topMargin = U.dp(18);
        hp.bottomMargin = U.dp(8);
        shade.addView(halo, hp);
        FrameLayout sgrab = new FrameLayout(a);
        View g2 = new View(a);
        g2.setBackground(U.round(0x4DFFFFFF, 3, 0, 0));
        sgrab.addView(g2, U.fl(U.dp(42), U.dp(5), Gravity.CENTER));
        sgrab.setClickable(true);
        shade.addView(sgrab, U.ll(-1, U.dp(28)));
        shade.setVisibility(View.INVISIBLE);
        root.addView(shade, U.fl(-1, -2, Gravity.TOP));

        flash = new FrameLayout(a);
        flash.setBackgroundColor(PINK);
        flash.setVisibility(View.GONE);
        root.addView(flash, new FrameLayout.LayoutParams(-1, -1));

        drag(band, true);
        drag(sgrab, false);

        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets s = in.getInsets(WindowInsets.Type.systemBars());
            top = s.top;
            ime = in.getInsets(WindowInsets.Type.ime()).bottom;
            bottom = Math.max(s.bottom, ime);
            place();
            return WindowInsets.CONSUMED;
        });
        showHome();
    }

    private FrameLayout.LayoutParams grabParams() {
        FrameLayout.LayoutParams p = U.fl(U.dp(42), U.dp(5), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        p.bottomMargin = U.dp(12);
        return p;
    }

    private void place() {
        // The handle sits just under the status bar: a pull from the very top edge would open the phone's own notifications.
        FrameLayout.LayoutParams bp = (FrameLayout.LayoutParams) band.getLayoutParams();
        bp.height = U.dp(BAND);
        bp.topMargin = top;
        band.setLayoutParams(bp);
        FrameLayout.LayoutParams w = (FrameLayout.LayoutParams) web.getLayoutParams();
        w.topMargin = top + U.dp(BAND);
        w.bottomMargin = ime;
        web.setLayoutParams(w);
        home.setPadding(0, top + U.dp(BAND), 0, bottom);
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) bar.getLayoutParams();
        p.setMargins(U.dp(14), 0, U.dp(14), bottom + U.dp(18));
        bar.setLayoutParams(p);
        shade.setPadding(U.dp(22), top + U.dp(24), U.dp(22), U.dp(4));
        if (!open) shade.post(() -> { if (!open) shade.setTranslationY(-shade.getHeight()); });
    }

    /** Pulling a handle moves the shade with the finger; a tap opens or closes it. */
    private void drag(View handle, boolean opens) {
        final float[] y0 = new float[1];
        final boolean[] moved = new boolean[1];
        handle.setOnTouchListener((v, e) -> {
            if (busy) return true;
            int sh = Math.max(1, shade.getHeight());
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    y0[0] = e.getRawY();
                    moved[0] = false;
                    if (opens && !open) prepare();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dy = e.getRawY() - y0[0];
                    if (Math.abs(dy) > U.dp(8)) moved[0] = true;
                    if (!moved[0]) return true;
                    float t = opens ? Math.min(0, -sh + dy) : Math.min(0, Math.max(-sh, dy));
                    shade.setTranslationY(t);
                    dim.setAlpha(1f + t / sh);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    float dy = e.getRawY() - y0[0];
                    if (!moved[0]) { if (opens) openShade(); else close(); }
                    else if (opens ? dy > sh / 3f : dy > -sh / 3f) openShade();
                    else close();
                    return true;
                }
            }
            return true;
        });
    }

    private void prepare() {
        U.keyboard(addr, false);
        U.keyboard(search, false);
        b.stats(s -> setCounts(new int[]{s.tabs, s.pages, s.cookies, s.data}));
        shade.setTranslationY(-shade.getHeight());
        shade.setVisibility(View.VISIBLE);
        dim.setVisibility(View.VISIBLE);
        dim.setAlpha(0f);
        flame.setVisibility(View.VISIBLE);
        check.setVisibility(View.INVISIBLE);
    }

    private void setCounts(int[] n) { for (int i = 0; i < 4; i++) rowCount[i].setText(String.valueOf(n[i])); }

    void openShade() {
        if (shade.getVisibility() != View.VISIBLE) prepare();
        open = true;
        lightIcons(true);
        shade.animate().translationY(0).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
        dim.animate().alpha(1f).setDuration(260).start();
    }

    void close() {
        open = false;
        lightIcons(false);
        shade.animate().translationY(-shade.getHeight()).setDuration(240).setInterpolator(new DecelerateInterpolator())
            .withEndAction(() -> { if (!open) shade.setVisibility(View.INVISIBLE); }).start();
        dim.animate().alpha(0f).setDuration(240).withEndAction(() -> { if (!open) dim.setVisibility(View.GONE); }).start();
    }

    private void lightIcons(boolean light) {
        WindowInsetsController c = a.getWindow().getInsetsController();
        if (c != null) c.setSystemBarsAppearance(light ? 0 : WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
    }

    void wipe() {
        if (busy || !(on[0] || on[1] || on[2] || on[3])) return;
        busy = true;
        int hgt = root.getHeight();
        flash.setTranslationY(-hgt);
        flash.setVisibility(View.VISIBLE);
        flash.animate().translationY(0).setDuration(420).setInterpolator(new DecelerateInterpolator()).withEndAction(() ->
            b.wipe(on[0], on[1], on[2], on[3], r -> {
                if (b.current() == null) showHome(); else changed();
                flame.setVisibility(View.INVISIBLE);
                check.setVisibility(View.VISIBLE);
                check.setScaleX(0f); check.setScaleY(0f);
                check.animate().scaleX(1f).scaleY(1f).setStartDelay(350).setDuration(300).start();
                U.countTo(rowCount, new int[]{r[0].tabs, r[0].pages, r[0].cookies, r[0].data}, new int[]{r[1].tabs, r[1].pages, r[1].cookies, r[1].data}, 300);
                flash.animate().translationY(-hgt).setStartDelay(80).setDuration(420).withEndAction(() -> flash.setVisibility(View.GONE)).start();
                h.postDelayed(() -> { busy = false; close(); }, 2200);
            })).start();
    }

    private void go(EditText e, boolean fresh) {
        e.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_GO || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN)) {
                String s = e.getText().toString();
                if (Browser.address(s) == null) return true;
                U.keyboard(e, false);
                if (fresh) b.openNew(s); else b.load(s);
                e.setText("");
                showBrowse();
                return true;
            }
            return false;
        });
        if (!fresh) e.setOnFocusChangeListener((v, has) -> {
            Browser.Tab t = b.current();
            String url = t == null ? "" : t.url;
            e.setText(has ? url : U.domain(url));
            if (has) e.selectAll();
        });
    }

    void showHome() {
        browsing = false;
        b.hide();
        U.fade(web, false);
        U.fade(bar, false);
        U.fade(home, true);
        changed();
    }

    void showBrowse() {
        if (b.current() == null) { showHome(); return; }
        browsing = true;
        U.fade(home, false);
        U.fade(web, true);
        U.fade(bar, true);
        changed();
    }

    private void cards() {
        strip.removeAllViews();
        stripScroll.setVisibility(b.tabs.isEmpty() ? View.GONE : View.VISIBLE);
        int w = Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.42f);
        for (int i = b.tabs.size() - 1; i >= 0; i--) {
            Browser.Tab t = b.tabs.get(i);
            int idx = i;
            FrameLayout card = new FrameLayout(a);
            LinearLayout in = U.col(a);
            in.setBackground(U.round(WHITE, 18, i == b.cur ? PINK : 0, i == b.cur ? 2 : 0));
            in.setElevation(U.dp(3));
            in.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), U.dp(18)); }
            });
            in.setClipToOutline(true);
            ImageView pic = new ImageView(a);
            pic.setScaleType(ImageView.ScaleType.MATRIX);
            pic.setBackgroundColor(0xFFEEF3F6);
            if (t.thumb != null) {
                pic.setImageBitmap(t.thumb);
                android.graphics.Matrix m = new android.graphics.Matrix();
                float s = (float) w / t.thumb.getWidth();
                m.setScale(s, s);
                pic.setImageMatrix(m);
            }
            in.addView(pic, U.ll(-1, U.dp(84)));
            TextView name = U.text(a, U.domain(t.url), 14, INK, 500);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setPadding(U.dp(12), U.dp(10), U.dp(12), U.dp(12));
            in.addView(name);
            card.addView(in, new FrameLayout.LayoutParams(-1, -2));
            FrameLayout x = new FrameLayout(a);
            GradientDrawable xg = new GradientDrawable();
            xg.setShape(GradientDrawable.OVAL);
            xg.setColor(0x990F1A22);
            x.setBackground(xg);
            x.addView(new U.Icon(a, "x", WHITE), U.fl(U.dp(14), U.dp(14), Gravity.CENTER));
            x.setContentDescription("Close tab");
            x.setElevation(U.dp(4));
            x.setOnClickListener(v -> { b.close(idx); cards(); });
            FrameLayout.LayoutParams xp = U.fl(U.dp(28), U.dp(28), Gravity.TOP | Gravity.END);
            xp.setMargins(0, U.dp(6), U.dp(6), 0);
            card.addView(x, xp);
            card.setOnClickListener(v -> { b.show(idx); showBrowse(); });
            LinearLayout.LayoutParams cp = U.ll(w, -2);
            cp.rightMargin = U.dp(12);
            strip.addView(card, cp);
        }
    }

    @Override public void changed() {
        count.setText(String.valueOf(b.tabs.size()));
        Browser.Tab t = b.current();
        if (t != null) {
            shield.setText(String.valueOf(t.blocked));
            if (!addr.hasFocus()) addr.setText(U.domain(t.url));
        }
        if (!browsing) cards();
    }

    @Override public void progress(int p) {
        progress.setScaleX(p / 100f);
        progress.setVisibility(p >= 100 ? View.INVISIBLE : View.VISIBLE);
        progress.bringToFront();
    }

    @Override public boolean back() {
        if (open) { if (!busy) close(); return true; }
        if (browsing) return b.back();
        if (b.current() != null) { b.show(b.cur); showBrowse(); return true; }
        return false;
    }

    @Override public void open(String url) {
        b.openNew(url);
        showBrowse();
    }

    @Override public void destroy() { b.destroy(); }
}
