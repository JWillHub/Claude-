package io.github.jwillhub.browser;

import android.app.Activity;
import android.graphics.Insets;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Look 1, Glass: drifting glows, a glass search pill, and a ring you hold to wipe everything. */
final class GlassLook implements MainActivity.Look, Browser.Ui {
    static final int GROUND = 0xFF0A0E13, INK = 0xFFEAF3F5, MUTED = 0x99EAF3F5, TEAL = 0xFF52E0CF, CHIP = 0xFF7FE9DC;
    static final int GLASS = 0x17FFFFFF, GLASS_LINE = 0x2EFFFFFF, DARK_GLASS = 0xE00E141A, DARK_LINE = 0x24FFFFFF;

    final Activity a;
    final FrameLayout root, web, home, switcher;
    final Views.Blobs blobs;
    final View progress;
    final LinearLayout done, dock, pill, list;
    final EditText search, addr;
    final TextView dockCount, pillCount, shield;
    final TextView[] stat = new TextView[4];
    final Views.Done ring;
    final Browser b;
    boolean browsing;
    int top, bottom, ime;

    GlassLook(Activity a, FrameLayout root) {
        this.a = a;
        this.root = root;
        root.setBackgroundColor(GROUND);

        blobs = new Views.Blobs(a);
        root.addView(blobs, new FrameLayout.LayoutParams(-1, -1));

        web = new FrameLayout(a);
        web.setBackgroundColor(0xFFFFFFFF);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        progress = new View(a);
        progress.setBackgroundColor(TEAL);
        progress.setPivotX(0);
        web.addView(progress, U.fl(-1, U.dp(2), Gravity.TOP));
        b = new Browser(a, web, this);

        // New tab page: the search pill in the middle, and after a wipe the closed ring and the counts above it.
        home = new FrameLayout(a);
        root.addView(home, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout mid = U.col(a);
        mid.setGravity(Gravity.CENTER);
        mid.setPadding(U.dp(22), 0, U.dp(22), U.dp(90));
        home.addView(mid, new FrameLayout.LayoutParams(-1, -1));

        done = U.col(a);
        done.setGravity(Gravity.CENTER_HORIZONTAL);
        done.setVisibility(View.GONE);
        ring = new Views.Done(a, TEAL, INK);
        done.addView(ring, U.ll(U.dp(150), U.dp(150)));
        String[] names = {"tabs", "history", "cookies", "site data"};
        LinearLayout grid = U.col(a);
        for (int r = 0; r < 2; r++) {
            LinearLayout row = U.row(a);
            for (int c = 0; c < 2; c++) {
                int i = r * 2 + c;
                LinearLayout box = U.col(a);
                box.setBackground(U.round(GLASS, 20, GLASS_LINE, 1));
                box.setPadding(U.dp(16), U.dp(14), U.dp(16), U.dp(14));
                stat[i] = U.text(a, "0", 28, INK, 300);
                box.addView(stat[i]);
                TextView l = U.text(a, names[i], 13, 0xB3EAF3F5, 500);
                l.setPadding(0, U.dp(4), 0, 0);
                box.addView(l);
                LinearLayout.LayoutParams p = U.ll(0, -2, 1);
                p.setMargins(c == 0 ? 0 : U.dp(5), r == 0 ? 0 : U.dp(10), c == 0 ? U.dp(5) : 0, 0);
                row.addView(box, p);
            }
            grid.addView(row, U.ll(-1, -2));
        }
        LinearLayout.LayoutParams gp = U.ll(Math.min(U.dp(360), a.getResources().getDisplayMetrics().widthPixels - U.dp(44)), -2);
        gp.topMargin = U.dp(26);
        done.addView(grid, gp);
        LinearLayout.LayoutParams dp = U.ll(-1, -2);
        dp.bottomMargin = U.dp(28);
        mid.addView(done, dp);

        LinearLayout sp = U.row(a);
        sp.setBackground(U.round(GLASS, 30, GLASS_LINE, 1));
        sp.setPadding(U.dp(22), 0, U.dp(22), 0);
        sp.addView(new U.Icon(a, "search", MUTED), U.ll(U.dp(22), U.dp(22)));
        search = U.field(a, 17, INK, MUTED, "Search or enter address");
        LinearLayout.LayoutParams sfp = U.ll(0, -1, 1);
        sfp.leftMargin = U.dp(12);
        sp.addView(search, sfp);
        mid.addView(sp, U.ll(-1, U.dp(60)));
        go(search, true);
        sp.setOnClickListener(v -> U.keyboard(search, true));

        dock = U.row(a);
        dock.setBackground(U.round(GLASS, 33, GLASS_LINE, 1));
        dock.setPadding(U.dp(10), 0, U.dp(10), 0);
        FrameLayout tb = button(dockCount = U.counter(a, INK), 24, "Tabs");
        tb.setOnClickListener(v -> openSwitcher());
        dock.addView(tb, U.ll(U.dp(50), U.dp(50)));
        FrameLayout plus = button(new U.Icon(a, "plus", INK), 22, "New tab");
        plus.setOnClickListener(v -> { showHome(false); U.keyboard(search, true); });
        LinearLayout.LayoutParams pp = U.ll(U.dp(50), U.dp(50));
        pp.setMargins(U.dp(6), 0, U.dp(6), 0);
        dock.addView(plus, pp);
        Views.Ring dockRing = new Views.Ring(a, INK);
        dockRing.onFire = this::wipe;
        dock.addView(dockRing, U.ll(U.dp(50), U.dp(50)));
        home.addView(dock, U.fl(-2, U.dp(66), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        // Browsing: the page fills the screen and a dark glass pill floats at the bottom.
        pill = U.row(a);
        pill.setBackground(U.round(DARK_GLASS, 31, DARK_LINE, 1));
        pill.setPadding(U.dp(8), 0, U.dp(6), 0);
        pill.setElevation(U.dp(10));
        FrameLayout pt = button(pillCount = U.counter(a, INK), 22, "Tabs");
        pt.setOnClickListener(v -> openSwitcher());
        pill.addView(pt, U.ll(U.dp(44), U.dp(44)));
        LinearLayout.LayoutParams lp = U.ll(U.dp(18), U.dp(18));
        lp.setMargins(U.dp(4), 0, U.dp(8), 0);
        pill.addView(new U.Icon(a, "lock", INK), lp);
        addr = U.field(a, 16, INK, MUTED, "Search or enter address");
        addr.setTypeface(U.font(a, 600));
        pill.addView(addr, U.ll(0, -1, 1));
        go(addr, false);
        LinearLayout chip = U.row(a);
        chip.addView(new U.Icon(a, "shield", CHIP), U.ll(U.dp(16), U.dp(16)));
        shield = U.text(a, "0", 13, CHIP, 600);
        shield.setPadding(U.dp(4), 0, U.dp(10), 0);
        chip.addView(shield);
        pill.addView(chip);
        Views.Ring pillRing = new Views.Ring(a, INK);
        pillRing.onFire = this::wipe;
        pill.addView(pillRing, U.ll(U.dp(50), U.dp(50)));
        pill.setVisibility(View.GONE);
        root.addView(pill, U.fl(-1, U.dp(62), Gravity.BOTTOM));

        // Open tabs, one glass row each.
        switcher = new FrameLayout(a);
        switcher.setBackgroundColor(0xF70A0E13);
        switcher.setElevation(U.dp(20));
        switcher.setVisibility(View.GONE);
        switcher.setClickable(true);
        ScrollView sv = new ScrollView(a);
        list = U.col(a);
        sv.addView(list, new FrameLayout.LayoutParams(-1, -2));
        switcher.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        root.addView(switcher, new FrameLayout.LayoutParams(-1, -1));

        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets s = in.getInsets(WindowInsets.Type.systemBars());
            top = s.top;
            ime = in.getInsets(WindowInsets.Type.ime()).bottom;
            bottom = Math.max(s.bottom, ime);
            place();
            return WindowInsets.CONSUMED;
        });
        showHome(false);
    }

    private FrameLayout button(View icon, int size, String label) {
        FrameLayout f = new FrameLayout(a);
        f.addView(icon, U.fl(U.dp(size), U.dp(size), Gravity.CENTER));
        f.setContentDescription(label);
        f.setClickable(true);
        f.setBackground(U.round(0, 25, 0, 0));
        return f;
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

    private void place() {
        FrameLayout.LayoutParams w = (FrameLayout.LayoutParams) web.getLayoutParams();
        w.topMargin = top;
        w.bottomMargin = ime;
        web.setLayoutParams(w);
        home.setPadding(0, top, 0, bottom);
        FrameLayout.LayoutParams d = (FrameLayout.LayoutParams) dock.getLayoutParams();
        d.bottomMargin = U.dp(22);
        dock.setLayoutParams(d);
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) pill.getLayoutParams();
        p.setMargins(U.dp(14), 0, U.dp(14), bottom + U.dp(18));
        pill.setLayoutParams(p);
        list.setPadding(U.dp(18), top + U.dp(20), U.dp(18), bottom + U.dp(20));
    }

    void showHome(boolean afterWipe) {
        browsing = false;
        b.hide();
        if (!afterWipe) done.setVisibility(View.GONE);
        U.fade(web, false);
        U.fade(pill, false);
        U.fade(home, true);
        blobs.setVisibility(View.VISIBLE);
        changed();
    }

    void showBrowse() {
        if (b.current() == null) { showHome(false); return; }
        browsing = true;
        done.setVisibility(View.GONE);
        U.fade(home, false);
        U.fade(web, true);
        U.fade(pill, true);
        blobs.setVisibility(View.GONE);
        changed();
    }

    void openSwitcher() {
        U.keyboard(addr, false);
        list.removeAllViews();
        LinearLayout head = U.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        FrameLayout add = button(new U.Icon(a, "plus", INK), 22, "New tab");
        add.setBackground(U.round(GLASS, 25, GLASS_LINE, 1));
        add.setOnClickListener(v -> { U.fade(switcher, false); showHome(false); U.keyboard(search, true); });
        head.addView(add, U.ll(U.dp(50), U.dp(50)));
        LinearLayout.LayoutParams hp = U.ll(-1, -2);
        hp.bottomMargin = U.dp(14);
        list.addView(head, hp);
        for (int i = b.tabs.size() - 1; i >= 0; i--) {
            Browser.Tab t = b.tabs.get(i);
            int idx = i;
            LinearLayout row = U.row(a);
            row.setBackground(U.round(GLASS, 22, i == b.cur ? TEAL : GLASS_LINE, i == b.cur ? 1.5f : 1));
            row.setPadding(U.dp(18), U.dp(14), U.dp(6), U.dp(14));
            LinearLayout txt = U.col(a);
            TextView title = U.text(a, t.title.isEmpty() ? U.domain(t.url) : t.title, 16, INK, 600);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            txt.addView(title);
            TextView dom = U.text(a, U.domain(t.url), 13, MUTED, 500);
            dom.setPadding(0, U.dp(5), 0, 0);
            txt.addView(dom);
            row.addView(txt, U.ll(0, -2, 1));
            FrameLayout x = button(new U.Icon(a, "x", MUTED), 18, "Close tab");
            x.setOnClickListener(v -> { b.close(idx); if (b.tabs.isEmpty()) { U.fade(switcher, false); showHome(false); } else openSwitcher(); });
            row.addView(x, U.ll(U.dp(44), U.dp(44)));
            row.setOnClickListener(v -> { U.fade(switcher, false); b.show(idx); showBrowse(); });
            LinearLayout.LayoutParams rp = U.ll(-1, -2);
            rp.bottomMargin = U.dp(10);
            list.addView(row, rp);
        }
        U.fade(switcher, true);
    }

    void wipe() {
        U.keyboard(addr, false);
        U.keyboard(search, false);
        b.wipe(true, true, true, true, r -> {
            U.fade(switcher, false);
            done.setVisibility(View.VISIBLE);
            showHome(true);
            ring.play();
            U.countTo(stat, new int[]{r[0].tabs, r[0].pages, r[0].cookies, r[0].data}, new int[]{r[1].tabs, r[1].pages, r[1].cookies, r[1].data}, 400);
        });
    }

    @Override public void changed() {
        String n = String.valueOf(b.tabs.size());
        dockCount.setText(n);
        pillCount.setText(n);
        Browser.Tab t = b.current();
        if (t != null) {
            shield.setText(String.valueOf(t.blocked));
            if (!addr.hasFocus()) addr.setText(U.domain(t.url));
        }
    }

    @Override public void progress(int p) {
        progress.setScaleX(p / 100f);
        progress.setVisibility(p >= 100 ? View.INVISIBLE : View.VISIBLE);
        progress.bringToFront();
    }

    @Override public boolean back() {
        if (switcher.getVisibility() == View.VISIBLE) { U.fade(switcher, false); return true; }
        if (browsing) {
            if (b.back()) return true;
            return false;
        }
        if (b.current() != null) { b.show(b.cur); showBrowse(); return true; }
        if (!b.tabs.isEmpty()) { b.show(b.tabs.size() - 1); showBrowse(); return true; }
        return false;
    }

    @Override public void open(String url) {
        b.openNew(url);
        showBrowse();
    }

    @Override public void destroy() { b.destroy(); }
}
