package io.github.jwillhub.mail;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The inbox: the Gmail / Outlook switch on top, the search bar, and the list (the only part that scrolls). */
public class MainActivity extends Activity {
    static final String EXTRA_PROFILE = "profile";

    /** what each profile is showing */
    static final class State {
        String role = Mail.INBOX;
        String query = "";
        List<Msg> list = new ArrayList<>();
        boolean more, loading, loaded;
        int unread;
        String error;
    }

    private final Map<String, State> states = new HashMap<>();
    private String profile;
    private final TextView[] toggles = new TextView[2];
    private final TextView[] badges = new TextView[2];
    private final LinearLayout[] toggleBoxes = new LinearLayout[2];
    private ListView list;
    private Rows rows;
    private EditText search;
    private TextView status;
    private FrameLayout body;
    private View setup;
    private View write;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.edgeToEdge(this);
        for (String id : Account.IDS) { State s = new State(); s.list = Cache.list(this, id, Mail.INBOX); s.unread = Cache.unread(this, id); states.put(id, s); }
        profile = getIntent().getStringExtra(EXTRA_PROFILE);
        if (profile == null) profile = App.lastProfile(this);
        build();
        show(profile, false);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String p = i.getStringExtra(EXTRA_PROFILE);
        if (p != null) show(p, true);
    }

    @Override protected void onResume() {
        super.onResume();
        draw();
        refresh(true);
        for (String id : Account.IDS) if (!id.equals(profile)) refreshCount(id);
        askForNotifications();
    }

    private void askForNotifications() {
        boolean any = Account.load(this, Account.GMAIL) != null || Account.load(this, Account.OUTLOOK) != null;
        if (any && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !App.prefs(this).getBoolean("askedNotify", false)) {
            App.prefs(this).edit().putBoolean("askedNotify", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    // ------------------------------------------------------------------ layout

    private void build() {
        Context c = this;
        FrameLayout root = new FrameLayout(c);
        root.setBackgroundColor(Color.BLACK);
        LinearLayout col = Ui.column(c);
        col.setFocusableInTouchMode(true);
        Ui.insets(col);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // the Gmail / Outlook switch, at the very top (no greeting header)
        LinearLayout seg = Ui.row(c);
        seg.setBackground(Ui.glass(c, 22));
        int six = Ui.dp(c, 6);
        seg.setPadding(six, six, six, six);
        for (int i = 0; i < 2; i++) {
            final String id = Account.IDS[i];
            LinearLayout box = Ui.row(c);
            box.setGravity(Gravity.CENTER);
            box.setMinimumHeight(Ui.dp(c, 46));
            box.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 12));
            TextView t = Ui.text(c, Account.label(id), 15, Ui.INK, 600);
            TextView n = Ui.text(c, "", 12, Color.WHITE, 700);
            n.setPadding(Ui.dp(c, 7), Ui.dp(c, 1), Ui.dp(c, 7), Ui.dp(c, 2));
            n.setBackground(Ui.pill(0x2EFFFFFF, Ui.dp(c, 99)));
            box.addView(t);
            LinearLayout.LayoutParams np = Ui.lp(-2, -2);
            np.leftMargin = Ui.dp(c, 8);
            box.addView(n, np);
            box.setOnClickListener(v -> show(id, true));
            box.setContentDescription(Account.label(id));
            LinearLayout.LayoutParams bp = Ui.lpw(1);
            if (i == 1) bp.leftMargin = six;
            seg.addView(box, bp);
            toggles[i] = t; badges[i] = n; toggleBoxes[i] = box;
        }
        col.addView(seg, Ui.margins(c, Ui.lp(-1, -2), 18, 12, 18, 16));

        // the glass card: search on top, then the list
        LinearLayout card = Ui.column(c);
        card.setBackground(Ui.glass(c, 28));
        card.setClipToOutline(true);
        card.setPadding(0, Ui.dp(c, 6), 0, 0);

        LinearLayout sr = Ui.row(c);
        sr.setBackground(Ui.field(c, 16));
        sr.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 4), 0);
        Icon si = new Icon(c, Icon.Kind.SEARCH);
        si.color = 0x8CEEF2FA;
        sr.addView(si, Ui.lp(Ui.dp(c, 20), Ui.dp(c, 20)));
        search = new EditText(c);
        search.setBackground(null);
        search.setTextColor(Ui.INK);
        search.setHintTextColor(0x8CEEF2FA);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        search.setTypeface(Ui.font(c, 500));
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 12));
        search.setOnEditorActionListener((v, action, ev) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) { runSearch(); return true; }
            return false;
        });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c2) { }
            public void onTextChanged(CharSequence s, int a, int b2, int c2) { }
            public void afterTextChanged(Editable e) {
                State s = st();
                if (e.length() == 0 && !s.query.isEmpty()) { s.query = ""; s.loaded = false; refresh(false); }
            }
        });
        sr.addView(search, Ui.lpw(1));
        View menu = Ui.iconButton(c, Icon.Kind.MENU, 40);
        menu.setBackground(Ui.press(null));
        menu.setContentDescription("Folders and settings");
        menu.setOnClickListener(this::menu);
        sr.addView(menu);
        card.addView(sr, Ui.margins(c, Ui.lp(-1, -2), 12, 10, 12, 4));

        status = Ui.text(c, "", 13, Ui.FAINT, 600);
        status.setPadding(Ui.dp(c, 18), Ui.dp(c, 6), Ui.dp(c, 18), Ui.dp(c, 4));
        status.setVisibility(View.GONE);
        status.setOnClickListener(v -> clearFilter());
        card.addView(status);

        body = new FrameLayout(c);
        list = new ListView(c);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(c, 96));
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setVerticalScrollBarEnabled(false);
        rows = new Rows();
        list.setAdapter(rows);
        list.setOnItemClickListener((p, v, pos, id) -> open(rows.get(pos)));
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int s) { }
            public void onScroll(AbsListView v, int first, int visible, int total) {
                State s = st();
                if (total > 0 && first + visible >= total - 6 && s.more && !s.loading && s.query.isEmpty()) loadMore();
            }
        });
        pullToRefresh();
        body.addView(list, new FrameLayout.LayoutParams(-1, -1));
        card.addView(body, Ui.lp(-1, 0));
        ((LinearLayout.LayoutParams) body.getLayoutParams()).weight = 1;
        col.addView(card, Ui.margins(c, Ui.lpw(1), 12, 0, 12, 12));
        LinearLayout.LayoutParams cp = (LinearLayout.LayoutParams) card.getLayoutParams();
        cp.width = -1; cp.height = 0; cp.weight = 1;

        // Write, floating over the bottom corner
        TextView w = Ui.text(c, "Write", 16, Color.WHITE, 700);
        w.setGravity(Gravity.CENTER);
        w.setPadding(Ui.dp(c, 22), Ui.dp(c, 15), Ui.dp(c, 22), Ui.dp(c, 15));
        w.setBackground(Ui.press(Ui.glass(c, 22)));
        w.setElevation(Ui.dp(c, 6));
        w.setOnClickListener(v -> startActivity(new Intent(this, ComposeActivity.class).putExtra(ComposeActivity.EXTRA_PROFILE, profile)));
        write = w;
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        root.addView(w, wp);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets s = in.getInsets(android.view.WindowInsets.Type.systemBars());
            wp.rightMargin = Ui.dp(c, 26) + s.right;
            wp.bottomMargin = Ui.dp(c, 28) + s.bottom;
            w.setLayoutParams(wp);
            col.dispatchApplyWindowInsets(in);
            return in;
        });
        setContentView(root);
    }

    /** drag down at the top of the list to check for new mail */
    private void pullToRefresh() {
        final float[] down = {-1};
        final boolean[] fired = {false};
        list.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: down[0] = atTop() ? e.getY() : -1; fired[0] = false; break;
                case MotionEvent.ACTION_MOVE:
                    if (down[0] < 0 && atTop()) down[0] = e.getY();
                    if (down[0] >= 0 && !fired[0] && e.getY() - down[0] > Ui.dp(this, 90)) { fired[0] = true; refresh(false); }
                    break;
                default: down[0] = -1;
            }
            return false;
        });
    }

    private boolean atTop() {
        return list.getChildCount() == 0 || (list.getFirstVisiblePosition() == 0 && list.getChildAt(0).getTop() >= 0);
    }

    private State st() { return states.get(profile); }

    private void show(String id, boolean user) {
        if (user && id.equals(profile) && st().loaded) { list.smoothScrollToPosition(0); }
        boolean changed = !id.equals(profile);
        profile = id;
        App.setLastProfile(this, id);
        if (changed) {
            search.clearFocus();
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
            search.setText(st().query);
            list.setSelection(0);
        }
        draw();
        if (changed || !st().loaded) refresh(true);
    }

    private void draw() {
        drawBadges();
        drawList();
    }

    private void drawBadges() {
        for (int i = 0; i < 2; i++) {
            String id = Account.IDS[i];
            boolean on = id.equals(profile);
            toggleBoxes[i].setBackground(on ? Ui.glow(this, 16) : Ui.press(null));
            toggleBoxes[i].setElevation(on ? Ui.dp(this, 8) : 0);
            if (on) { toggleBoxes[i].setOutlineSpotShadowColor(Ui.GLOW); toggleBoxes[i].setOutlineAmbientShadowColor(Ui.GLOW); }
            toggles[i].setTextColor(on ? Color.WHITE : 0x99EEF2FA);
            int n = states.get(id).unread;
            badges[i].setText(n > 999 ? "999+" : String.valueOf(n));
            badges[i].setVisibility(n > 0 ? View.VISIBLE : View.GONE);
            badges[i].setBackground(Ui.pill(on ? Color.WHITE : 0x2EFFFFFF, Ui.dp(this, 99)));
            badges[i].setTextColor(on ? 0xFF4A5BE0 : Color.WHITE);
        }
    }

    private void drawList() {
        State s = st();
        Account a = Account.load(this, profile);
        search.setHint("Search " + (Mail.INBOX.equals(s.role) ? Account.label(profile) : roleName(s.role)));
        search.setEnabled(a != null);
        write.setVisibility(a != null ? View.VISIBLE : View.GONE);
        if (a == null) { showSetup(); rows.set(new ArrayList<>()); status.setVisibility(View.GONE); return; }
        if (setup != null) { body.removeView(setup); setup = null; }
        rows.set(s.list);
        String line = null;
        if (!s.query.isEmpty()) line = "Results for \u201c" + s.query + "\u201d  \u00b7  Clear";
        else if (!Mail.INBOX.equals(s.role)) line = roleName(s.role) + "  \u00b7  Back to Inbox";
        if (s.error != null) line = (line == null ? "" : line + "\n") + s.error;
        else if (s.loading && s.list.isEmpty()) line = (line == null ? "" : line + "\n") + "Checking for mail\u2026";
        else if (s.loaded && s.list.isEmpty()) line = (line == null ? "" : line + "\n") + (s.query.isEmpty() ? "Nothing here." : "No mail matches.");
        status.setText(line == null ? "" : line);
        status.setTextColor(s.error != null ? Ui.DANGER : Ui.FAINT);
        status.setVisibility(line == null ? View.GONE : View.VISIBLE);
    }

    private static String roleName(String role) {
        return Mail.SENT.equals(role) ? "Sent" : Mail.TRASH.equals(role) ? "Trash" : "Inbox";
    }

    private void showSetup() {
        if (setup != null) body.removeView(setup);
        Context c = this;
        LinearLayout p = Ui.column(c);
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        p.setPadding(Ui.dp(c, 24), Ui.dp(c, 40), Ui.dp(c, 24), Ui.dp(c, 24));
        boolean g = Account.GMAIL.equals(profile);
        p.addView(Ui.text(c, g ? "Add your Gmail" : "Add your work Outlook", 22, Ui.INK, 800));
        TextView t = Ui.text(c, g
                ? "Sign in with an app password from your Google account. It takes about two minutes, and the steps are on the next screen."
                : "Your work account needs The Guidance Center\u2019s IT to approve this app before it can sign in. The next screen has what to ask them for.", 15, Ui.DIM, 500);
        t.setGravity(Gravity.CENTER);
        p.addView(t, Ui.margins(c, Ui.lp(-1, -2), 0, 12, 0, 22));
        TextView b = Ui.button(c, g ? "Set up Gmail" : "Set up Outlook", true);
        b.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class).putExtra(SetupActivity.EXTRA_PROFILE, profile)));
        p.addView(b, Ui.lp(-1, -2));
        setup = p;
        body.addView(p, new FrameLayout.LayoutParams(-1, -2));
    }

    // ------------------------------------------------------------------ loading

    private void refresh(boolean quiet) {
        Account a = Account.load(this, profile);
        if (a == null) return;
        final String id = profile;
        final State s = states.get(id);
        if (!s.query.isEmpty()) { runSearch(); return; }
        s.loading = true;
        if (!quiet) { status.setText("Checking for new mail\u2026"); status.setTextColor(Ui.FAINT); status.setVisibility(View.VISIBLE); }
        final String role = s.role;
        Mail m = Mail.of(this, a);
        m.run(() -> m.list(role, 50, 0), (page, err) -> {
            s.loading = false;
            if (!role.equals(s.role) || !s.query.isEmpty()) return;
            if (err != null) { s.error = Mail.explain(a, err); }
            else {
                s.error = null;
                s.loaded = true;
                keepPreviews(s.list, page.list);
                s.list = page.list;
                s.more = page.more;
                s.unread = page.unread;
                Cache.save(this, id, role, s.list, s.unread);
                fillPreviews(m, id, role, s.list);
            }
            if (id.equals(profile)) draw(); else drawBadges();
        });
    }


    private void refreshCount(String id) {
        Account a = Account.load(this, id);
        if (a == null) return;
        Mail m = Mail.of(this, a);
        m.run(m::unread, (n, err) -> {
            if (err == null && n != null) { states.get(id).unread = n; drawBadges(); }
        });
    }

    private void keepPreviews(List<Msg> old, List<Msg> fresh) {
        Map<Long, String> pv = new HashMap<>();
        for (Msg o : old) if (!o.preview.isEmpty()) pv.put(o.uid, o.preview);
        for (Msg f : fresh) if (f.preview.isEmpty() && pv.containsKey(f.uid)) f.preview = pv.get(f.uid);
    }

    private void fillPreviews(Mail m, String id, String role, List<Msg> l) {
        List<Long> need = new ArrayList<>();
        for (Msg x : l) if (x.preview.isEmpty()) { need.add(x.uid); if (need.size() >= 60) break; } else m.rememberPreview(role, x.uid, x.preview);
        if (need.isEmpty()) return;
        m.run(() -> m.previews(role, need), (map, err) -> {
            if (map == null) return;
            State s = states.get(id);
            for (Msg x : s.list) { String p = map.get(x.uid); if (p != null) x.preview = p; }
            if (role.equals(s.role) && s.query.isEmpty()) Cache.save(this, id, role, s.list, s.unread);
            if (id.equals(profile)) rows.notifyDataSetChanged();
        });
    }

    private void loadMore() {
        Account a = Account.load(this, profile);
        if (a == null) return;
        final State s = st();
        final String id = profile, role = s.role;
        if (s.list.isEmpty()) return;
        long last = s.list.get(s.list.size() - 1).uid;
        s.loading = true;
        Mail m = Mail.of(this, a);
        m.run(() -> m.list(role, 50, last), (page, err) -> {
            s.loading = false;
            if (err != null || !role.equals(s.role) || !s.query.isEmpty()) return;
            s.list.addAll(page.list);
            s.more = page.more;
            fillPreviews(m, id, role, page.list);
            if (id.equals(profile)) rows.notifyDataSetChanged();
        });
    }

    private void runSearch() {
        Account a = Account.load(this, profile);
        if (a == null) return;
        String q = search.getText().toString().trim();
        if (q.isEmpty()) { clearFilter(); return; }
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
        final State s = st();
        final String id = profile, role = s.role;
        s.query = q;
        s.loading = true;
        s.error = null;
        s.list = new ArrayList<>();
        draw();
        status.setText("Searching\u2026");
        status.setVisibility(View.VISIBLE);
        Mail m = Mail.of(this, a);
        m.run(() -> m.search(role, q), (page, err) -> {
            s.loading = false;
            if (!q.equals(s.query)) return;
            s.loaded = true;
            if (err != null) s.error = Mail.explain(a, err);
            else { s.list = page.list; s.more = false; fillPreviews(m, id, role, s.list); }
            if (id.equals(profile)) draw();
        });
    }

    private void clearFilter() {
        State s = st();
        if (!s.query.isEmpty()) { s.query = ""; search.setText(""); }
        else if (!Mail.INBOX.equals(s.role)) { s.role = Mail.INBOX; s.list = Cache.list(this, profile, Mail.INBOX); }
        else return;
        s.error = null;
        s.loaded = false;
        draw();
        refresh(false);
    }

    private void menu(View anchor) {
        PopupMenu pm = new PopupMenu(new ContextThemeWrapper(this, android.R.style.Theme_Material), anchor, Gravity.END);
        pm.getMenu().add(0, 1, 0, "Inbox");
        pm.getMenu().add(0, 2, 1, "Sent");
        pm.getMenu().add(0, 3, 2, "Trash");
        pm.getMenu().add(0, 4, 3, "Settings");
        pm.setOnMenuItemClickListener(it -> {
            if (it.getItemId() == 4) { startActivity(new Intent(this, SettingsActivity.class)); return true; }
            String role = it.getItemId() == 2 ? Mail.SENT : it.getItemId() == 3 ? Mail.TRASH : Mail.INBOX;
            State s = st();
            s.role = role;
            s.query = "";
            search.setText("");
            s.error = null;
            s.loaded = false;
            s.list = Cache.list(this, profile, role);
            list.setSelection(0);
            draw();
            refresh(false);
            return true;
        });
        pm.show();
    }

    private void open(Msg m) {
        if (m == null) return;
        if (!m.seen) { m.seen = true; if (Mail.INBOX.equals(st().role) && st().unread > 0) st().unread--; draw(); }
        startActivity(new Intent(this, ReadActivity.class)
                .putExtra(ReadActivity.EXTRA_PROFILE, profile)
                .putExtra(ReadActivity.EXTRA_ROLE, st().role)
                .putExtra(ReadActivity.EXTRA_UID, m.uid));
    }

    // ------------------------------------------------------------------ rows

    private final class Rows extends BaseAdapter {
        private List<Msg> items = new ArrayList<>();
        void set(List<Msg> l) { items = l; notifyDataSetChanged(); }
        public int getCount() { return items.size(); }
        public Msg getItem(int i) { return i >= 0 && i < items.size() ? items.get(i) : null; }
        Msg get(int i) { return getItem(i); }
        public long getItemId(int i) { return items.get(i).uid; }

        public View getView(int i, View v, ViewGroup parent) {
            Holder h = v == null ? new Holder(parent.getContext()) : (Holder) v.getTag();
            Msg m = items.get(i);
            boolean sent = Mail.SENT.equals(st().role);
            h.av.setText(Ui.initials(m.who()));
            h.from.setText(m.who().isEmpty() ? "(no sender)" : m.who());
            h.from.setTypeface(Ui.font(MainActivity.this, m.seen ? 600 : 800));
            h.dot.setVisibility(m.seen || sent ? View.GONE : View.VISIBLE);
            h.time.setText(Mail.when(m.date));
            h.subject.setText(m.subject.isEmpty() ? "(no subject)" : m.subject);
            h.subject.setTextColor(m.seen ? 0xD9EEF2FA : Ui.INK);
            h.preview.setText(m.preview);
            h.preview.setVisibility(m.preview.isEmpty() ? View.INVISIBLE : View.VISIBLE);
            h.clip.setVisibility(m.attach ? View.VISIBLE : View.GONE);
            h.line.setVisibility(i == items.size() - 1 ? View.INVISIBLE : View.VISIBLE);
            return h.root;
        }
    }

    private static final class Holder {
        final LinearLayout root;
        final TextView av, from, time, subject, preview;
        final View dot, line;
        final Icon clip;

        Holder(Context c) {
            root = Ui.column(c);
            root.setBackground(Ui.press(null));
            LinearLayout r = Ui.row(c);
            r.setGravity(Gravity.TOP);
            r.setPadding(Ui.dp(c, 14), Ui.dp(c, 13), Ui.dp(c, 14), Ui.dp(c, 13));
            av = Ui.avatar(c, "", 40);
            r.addView(av, Ui.lp(Ui.dp(c, 40), Ui.dp(c, 40)));
            LinearLayout b = Ui.column(c);
            LinearLayout top = Ui.row(c);
            from = Ui.line(c, "", 16, Ui.INK, 700);
            top.addView(from, new LinearLayout.LayoutParams(-2, -2, 0));
            ((LinearLayout.LayoutParams) from.getLayoutParams()).weight = 0;
            dot = new View(c);
            dot.setBackground(Ui.circle(Ui.ACCENT, 0, 0));
            dot.setElevation(Ui.dp(c, 3));
            dot.setOutlineSpotShadowColor(Ui.ACCENT);
            dot.setOutlineAmbientShadowColor(Ui.ACCENT);
            LinearLayout.LayoutParams dp = Ui.lp(Ui.dp(c, 8), Ui.dp(c, 8));
            dp.leftMargin = Ui.dp(c, 7); dp.rightMargin = Ui.dp(c, 4);
            top.addView(dot, dp);
            View gap = new View(c);
            top.addView(gap, Ui.lpw(1));
            clip = new Icon(c, Icon.Kind.CLIP);
            clip.color = 0x99EEF2FA;
            LinearLayout.LayoutParams cp = Ui.lp(Ui.dp(c, 16), Ui.dp(c, 16));
            cp.rightMargin = Ui.dp(c, 6);
            top.addView(clip, cp);
            time = Ui.text(c, "", 13, 0xA6EEF2FA, 500);
            top.addView(time);
            // the name shrinks before the time does
            from.setMaxWidth(c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 190));
            b.addView(top);
            subject = Ui.line(c, "", 15, Ui.INK, 600);
            b.addView(subject, Ui.margins(c, Ui.lp(-1, -2), 0, 4, 0, 0));
            preview = Ui.line(c, "", 14, Ui.DIM, 500);
            b.addView(preview, Ui.margins(c, Ui.lp(-1, -2), 0, 3, 0, 0));
            LinearLayout.LayoutParams bp = Ui.lpw(1);
            bp.leftMargin = Ui.dp(c, 12);
            r.addView(b, bp);
            root.addView(r);
            line = new View(c);
            line.setBackgroundColor(Ui.LINE);
            root.addView(line, Ui.margins(c, Ui.lp(-1, Math.max(1, Ui.dp(c, 1))), 14, 0, 14, 0));
            root.setTag(this);
        }
    }
}
