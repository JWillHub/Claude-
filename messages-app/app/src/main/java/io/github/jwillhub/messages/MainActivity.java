package io.github.jwillhub.messages;

import android.Manifest;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.AbsListView;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The chat list: a rounded card of conversations, newest first, that slides up over the search and circles. */
public class MainActivity extends Base {
    boolean archiveMode() { return this instanceof ArchivedActivity; }
    private TextView archivedLink;
    private final List<Data.Convo> all = new ArrayList<>(), shown = new ArrayList<>();
    private ListView list;
    private LinearLayout setup, searchRow;
    private TextView empty;
    private EditText search;
    private Set<Long> bodyHits;
    private final Adapter adapter = new Adapter();
    private boolean askedPerms;
    private final java.util.LinkedHashSet<Long> picked = new java.util.LinkedHashSet<>();
    private final java.util.Set<Long> hidden = new java.util.HashSet<>();
    private LinearLayout normalBar, pickBar;
    private TextView pickCount, undoBar;
    private ImageView pickRead, pickMore;
    private View fabView;
    private Runnable pendingDelete;

    /** the list: the chat card's top edge starts under the header and slides up over it as you scroll */
    static final class SheetList extends ListView {
        private boolean passing;
        SheetList(android.content.Context c) { super(c); }
        int cardTop() { return getFirstVisiblePosition() == 0 && getChildCount() > 0 ? getChildAt(0).getBottom() : 0; }
        @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) passing = e.getY() < cardTop();
            if (passing) { if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP || e.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) passing = false; return false; }
            return super.dispatchTouchEvent(e);
        }
    }

    private LinearLayout header, pins;
    private FrameLayout card;
    private View spacer, scrim;
    private int insetTop, insetBottom;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Notify.channel(this);
        FrameLayout root = new FrameLayout(this);
        int fg = t.onBg();

        // the header: title, search and the pinned circles, all on the moving background
        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 18));
        root.addView(header, new FrameLayout.LayoutParams(-1, -2));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMinimumHeight(Ui.dp(this, 64));
        if (archiveMode()) {
            ImageView back = Ui.barIcon(this, "back", fg, "Back");
            bar.addView(back);
            back.setOnClickListener(v -> finish());
        }
        TextView name = Ui.title(this, archiveMode() ? "Archived" : "Messages", archiveMode() ? 26 : 32, fg);
        name.setPadding(Ui.dp(this, archiveMode() ? 2 : 6), 0, 0, 0);
        bar.addView(name, Ui.weight());
        ImageView gear = Ui.barIcon(this, "sliders", fg, "Settings");
        ImageView menu = Ui.barIcon(this, "more", fg, "More");
        bar.addView(gear); bar.addView(menu);
        menu.setOnClickListener(v -> mainMenu());
        gear.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        header.addView(bar);
        normalBar = bar;
        pickBar = new LinearLayout(this);
        pickBar.setGravity(Gravity.CENTER_VERTICAL);
        pickBar.setMinimumHeight(Ui.dp(this, 64));
        ImageView done = Ui.barIcon(this, "close", fg, "Stop picking");
        pickBar.addView(done);
        done.setOnClickListener(v -> endPick());
        pickCount = Ui.title(this, "", 22, fg);
        pickCount.setPadding(Ui.dp(this, 4), 0, 0, 0);
        pickBar.addView(pickCount, Ui.weight());
        ImageView all = Ui.barIcon(this, "selectall", fg, "Select all");
        pickRead = Ui.barIcon(this, "read", fg, "Mark as read");
        pickMore = Ui.barIcon(this, "more", fg, "More");
        ImageView trash = Ui.barIcon(this, "trash", fg, "Delete");
        ImageView arch = Ui.barIcon(this, archiveMode() ? "unarchive" : "archive", fg, archiveMode() ? "Move out of archive" : "Archive");
        pickBar.addView(all); pickBar.addView(pickRead); pickBar.addView(arch); pickBar.addView(pickMore); pickBar.addView(trash);
        arch.setOnClickListener(v -> {
            List<Data.Convo> sel = pickedConvos();
            for (Data.Convo c : sel) Extras.archive(this, c.thread, !archiveMode());
            endPick(); filter();
            Toast.makeText(this, archiveMode() ? "Moved back to your chats" : (sel.size() == 1 ? "Archived" : sel.size() + " chats archived"), Toast.LENGTH_SHORT).show();
        });
        all.setOnClickListener(v -> selectAll());
        pickRead.setOnClickListener(v -> { List<Data.Convo> sel = pickedConvos(); endPick(); bg(() -> { for (Data.Convo c : sel) { Data.markRead(this, c.thread); Notify.cancel(this, c.thread); } }); });
        pickMore.setOnClickListener(v -> { List<Data.Convo> sel = pickedConvos(); if (sel.size() == 1) { endPick(); options(sel.get(0)); } });
        trash.setOnClickListener(v -> deletePicked());
        pickBar.setVisibility(View.GONE);
        header.addView(pickBar);

        // search, always there
        searchRow = new LinearLayout(this);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setBackground(Ui.box(Ui.soft(t), Ui.dp(this, 25), 0, 0));
        searchRow.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 4), 0);
        ImageView mag = new ImageView(this);
        mag.setImageDrawable(new Icon("search", Ui.withAlpha(t.textOn(t.theirs), 0x8C), Ui.dp(this, 1.9f)));
        searchRow.addView(mag, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        search = field("Search");
        search.setBackground(null);
        search.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 6), 0);
        searchRow.addView(search, Ui.weight());
        ImageView close = Ui.barIcon(this, "close", t.textOn(t.theirs), "Close search");
        close.setVisibility(View.GONE);
        searchRow.addView(close);
        close.setOnClickListener(v -> { search.setText(""); hideKeyboard(search); search.clearFocus(); });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            public void onTextChanged(CharSequence s, int a, int b2, int c) { }
            public void afterTextChanged(Editable e) { close.setVisibility(e.length() > 0 ? View.VISIBLE : View.GONE); runSearch(); }
        });
        LinearLayout.LayoutParams srl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 50)); srl.topMargin = Ui.dp(this, 6);
        header.addView(searchRow, srl);

        // the round circles: pinned chats first, then the most recent
        pins = new LinearLayout(this);
        pins.setPadding(0, Ui.dp(this, 20), 0, 0);
        header.addView(pins, new LinearLayout.LayoutParams(-1, -2));

        // setup card, only until Messages is the texting app
        setup = new LinearLayout(this);
        setup.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2); slp.topMargin = Ui.dp(this, 14);
        header.addView(setup, slp);

        // the see-through card the list sits on
        card = new FrameLayout(this);
        GradientDrawable cg = new GradientDrawable();
        cg.setColor(Ui.card(t));
        float cr = Ui.dp(this, 32);
        cg.setCornerRadii(new float[]{cr, cr, cr, cr, 0, 0, 0, 0});
        card.setBackground(cg);
        View handle = new View(this);
        handle.setBackground(Ui.box(Ui.withAlpha(t.onPanel(), 0x40), Ui.dp(this, 2), 0, 0));
        FrameLayout.LayoutParams hl = Ui.frame(Ui.dp(this, 38), Ui.dp(this, 4), Gravity.TOP | Gravity.CENTER_HORIZONTAL); hl.topMargin = Ui.dp(this, 10);
        card.addView(handle, hl);
        empty = Ui.text(this, "", 16, Ui.withAlpha(t.onPanel(), 0xB3));
        empty.setTypeface(Ui.comicRegular(this));
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(Ui.dp(this, 30), Ui.dp(this, 56), Ui.dp(this, 30), 0);
        card.addView(empty, Ui.frame(-1, -2, Gravity.TOP));
        FrameLayout.LayoutParams cl0 = new FrameLayout.LayoutParams(-1, -1); cl0.leftMargin = Ui.dp(this, 6); cl0.rightMargin = Ui.dp(this, 6);
        root.addView(card, cl0);

        SheetList sl = new SheetList(this);
        list = sl;
        InsetDrawable line = new InsetDrawable(new ColorDrawable(Ui.withAlpha(t.onPanel(), 0x14)), Ui.dp(this, 88), 0, Ui.dp(this, 26), 0);
        list.setDivider(line); list.setDividerHeight(Math.max(1, Ui.dp(this, 0.7f)));
        list.setHeaderDividersEnabled(false); list.setFooterDividersEnabled(false);
        list.setSelector(new ColorDrawable(0));
        list.setClipToPadding(false);
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        spacer = new View(this);
        spacer.setLayoutParams(new AbsListView.LayoutParams(-1, Ui.dp(this, 300)));
        list.addHeaderView(spacer, null, false);
        View gap = new View(this);
        gap.setLayoutParams(new AbsListView.LayoutParams(-1, Ui.dp(this, 20)));
        list.addHeaderView(gap, null, false);
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(-1, -1); ll.leftMargin = Ui.dp(this, 6); ll.rightMargin = Ui.dp(this, 6);
        root.addView(list, ll);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int s) { if (s != SCROLL_STATE_IDLE) hideKeyboard(v); }
            public void onScroll(AbsListView v, int first, int count, int total) { placeCard(); }
        });
        header.addOnLayoutChangeListener((v, l, tp, r, bt, ol, ot, or, ob) -> {
            int want = header.getHeight();
            if (spacer.getLayoutParams().height != want) { spacer.getLayoutParams().height = want; spacer.requestLayout(); }
            placeCard();
        });

        // a strip of background color behind the status bar, so chats sliding up don't sit under the clock
        scrim = new View(this);
        scrim.setBackgroundColor(t.bg);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, 0));

        // Start chat button
        LinearLayout fab = new LinearLayout(this);
        fab.setGravity(Gravity.CENTER);
        fab.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 22), 0);
        fab.setBackground(Ui.press(Ui.box(t.accent, Ui.dp(this, 20), 0, 0), t.textOn(t.accent)));
        fab.setElevation(Ui.dp(this, 6));
        ImageView pen = new ImageView(this);
        pen.setImageDrawable(new Icon("pencil", t.textOn(t.accent), Ui.dp(this, 2f)));
        fab.addView(pen, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        TextView nw = Ui.text(this, "Start chat", 16, t.textOn(t.accent));
        nw.setTypeface(Ui.medium(this));
        nw.setPadding(Ui.dp(this, 10), 0, 0, 0);
        fab.addView(nw);
        fab.setContentDescription("New chat");
        FrameLayout.LayoutParams flp = Ui.frame(-2, Ui.dp(this, 58), Gravity.END | Gravity.BOTTOM);
        flp.rightMargin = Ui.dp(this, 20); flp.bottomMargin = Ui.dp(this, 22);
        root.addView(fab, flp);
        fabView = fab;
        undoBar = Ui.text(this, "", 15, t.textOn(t.accent));
        undoBar.setTypeface(Ui.medium(this));
        undoBar.setGravity(Gravity.CENTER);
        undoBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 14));
        undoBar.setBackground(Ui.press(Ui.box(t.accent, Ui.dp(this, 22), 0, 0), t.textOn(t.accent)));
        undoBar.setElevation(Ui.dp(this, 6));
        FrameLayout.LayoutParams ul = Ui.frame(-2, -2, Gravity.BOTTOM | Gravity.START); ul.bottomMargin = Ui.dp(this, 26); ul.leftMargin = Ui.dp(this, 18);
        root.addView(undoBar, ul);
        undoBar.setVisibility(View.GONE);
        undoBar.setOnClickListener(v -> undo());
        fab.setOnClickListener(v -> startActivity(new Intent(this, NewChatActivity.class)));
        if (archiveMode()) fab.setVisibility(View.GONE);

        // "Archived chats" link at the end of the list
        archivedLink = Ui.text(this, "", 15, Ui.withAlpha(t.onPanel(), 0xB3));
        archivedLink.setGravity(Gravity.CENTER);
        archivedLink.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 18));
        archivedLink.setOnClickListener(v -> startActivity(new Intent(this, ArchivedActivity.class)));
        list.addFooterView(archivedLink, null, true);
        list.setAdapter(adapter);

        root.setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets s = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            android.graphics.Insets k = ins.getInsets(WindowInsets.Type.ime());
            insetTop = s.top; insetBottom = Math.max(s.bottom, k.bottom);
            header.setPadding(Ui.dp(this, 16) + s.left, s.top + Ui.dp(this, 4), Ui.dp(this, 16) + s.right, Ui.dp(this, 18));
            scrim.getLayoutParams().height = s.top; scrim.requestLayout();
            list.setPadding(0, 0, 0, insetBottom + Ui.dp(this, 100));
            ((FrameLayout.LayoutParams) fab.getLayoutParams()).bottomMargin = insetBottom + Ui.dp(this, 22);
            ((FrameLayout.LayoutParams) undoBar.getLayoutParams()).bottomMargin = insetBottom + Ui.dp(this, 26);
            fab.requestLayout();
            return WindowInsets.CONSUMED;
        });

        setContentView(root);
    }

    /** keeps the card's rounded top right under the header, and fades the header as the card covers it */
    private void placeCard() {
        if (card == null || list == null) return;
        int top = ((SheetList) list).cardTop();
        card.setTranslationY(Math.max(top, insetTop));
        float room = Math.max(1, header.getHeight() - insetTop);
        float k = Math.max(0f, Math.min(1f, (top - insetTop) / room));
        header.setAlpha(k < 0.35f ? 0f : (k - 0.35f) / 0.65f);
    }

    /** the round circles at the top: pinned chats, then the newest ones, four in all */
    private void buildPins() {
        pins.removeAllViews();
        boolean show = !archiveMode() && Prefs.circles(this) && search.getText().length() == 0 && !all.isEmpty() && picked.isEmpty();
        pins.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        java.util.Set<Long> pinned = Extras.pinned(this), arch = Extras.archived(this);
        List<Data.Convo> pick = new ArrayList<>();
        for (Data.Convo v : all) if (pinned.contains(v.thread) && !hidden.contains(v.thread) && pick.size() < 4) pick.add(v);
        for (Data.Convo v : all) if (!pick.contains(v) && !arch.contains(v.thread) && !hidden.contains(v.thread) && pick.size() < 4) pick.add(v);
        int fg = t.onBg();
        for (Data.Convo v : pick) {
            LinearLayout one = new LinearLayout(this);
            one.setOrientation(LinearLayout.VERTICAL);
            one.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout face = new FrameLayout(this);
            String key = v.addresses.isEmpty() ? "" : v.addresses.get(0);
            TextView a = Ui.avatar(this, v.title(this), 60, t, Ui.personColor(t, key));
            face.addView(a, new FrameLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 60)));
            if (v.unread > 0) {
                View dot = new View(this);
                dot.setBackground(Ui.ring(t.accent, Ui.dp(this, 8), t.bg, Ui.dp(this, 2.5f)));
                face.addView(dot, Ui.frame(Ui.dp(this, 16), Ui.dp(this, 16), Gravity.END | Gravity.TOP));
            }
            one.addView(face, new LinearLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 60)));
            String full = v.title(this);
            String first = v.group() || full.isEmpty() || !Character.isLetter(full.charAt(0)) ? full : full.split(" ")[0];
            TextView n = Ui.text(this, first, 12, fg);
            n.setSingleLine(true); n.setEllipsize(TextUtils.TruncateAt.END);
            n.setGravity(Gravity.CENTER);
            n.setPadding(Ui.dp(this, 2), Ui.dp(this, 7), Ui.dp(this, 2), 0);
            one.addView(n, new LinearLayout.LayoutParams(-1, -2));
            one.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            one.setBackground(Ui.press(new ColorDrawable(0), fg));
            one.setOnClickListener(x -> startActivity(new Intent(this, ChatActivity.class).putExtra("thread", v.thread)));
            one.setOnLongClickListener(x -> { options(v); return true; });
            pins.addView(one, Ui.weight());
        }
        for (int i = pick.size(); i < 4; i++) pins.addView(new android.widget.Space(this), new LinearLayout.LayoutParams(0, 1, 1f));
    }

    EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setTypeface(Ui.comicRegular(this)); e.setTextSize(15);
        int fg = t.textOn(t.theirs);
        e.setTextColor(fg); e.setHintTextColor(Ui.withAlpha(fg, 0x8C));
        e.setSingleLine(true); e.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        e.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        e.setMinHeight(Ui.dp(this, 50));
        Ui.selection(e, t, t.theirs);
        e.setBackground(Ui.box(Ui.soft(t), Ui.dp(this, 25), 0, 0));
        return e;
    }

    @Override protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        buildSetup();
        if (isDefault(this) && !askedPerms) { askedPerms = true; askPermissions(); }
        reload();
    }

    @Override void onDataChanged() { reload(); }

    private void reload() {
        if (!isDefault(this) && checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            all.clear(); filter(); return;
        }
        bg(() -> {
            if (isDefault(this)) Trash.purge(this);
            List<Data.Convo> got = Data.convos(this);
            for (Data.Convo v : got) v.title(this); // warms the name cache off the main thread
            ui(() -> { all.clear(); all.addAll(got); filter(); });
        });
    }


    private void runSearch() {
        String q = search.getText().toString().trim();
        if (q.length() < 2) { bodyHits = null; filter(); return; }
        bg(() -> { Set<Long> hits = Data.searchBodies(this, q); ui(() -> { if (q.equals(search.getText().toString().trim())) { bodyHits = hits; filter(); } }); });
        filter();
    }

    private void filter() {
        shown.clear();
        String q = search == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
        String digits = q.replaceAll("[^0-9]", "");
        java.util.Set<Long> arch = Extras.archived(this);
        int archivedCount = 0;
        for (Data.Convo v : all) {
            if (hidden.contains(v.thread)) continue;
            if (arch.contains(v.thread)) archivedCount++;
            if (arch.contains(v.thread) != archiveMode()) continue;
            if (q.isEmpty()) { shown.add(v); continue; }
            boolean hit = v.title(this).toLowerCase(Locale.ROOT).contains(q)
                    || (v.snippet != null && v.snippet.toLowerCase(Locale.ROOT).contains(q))
                    || (bodyHits != null && bodyHits.contains(v.thread));
            if (!hit && digits.length() >= 3) for (String a : v.addresses) if (a.replaceAll("[^0-9]", "").contains(digits)) { hit = true; break; }
            if (hit) shown.add(v);
        }
        adapter.notifyDataSetChanged();
        buildPins();
        list.post(this::placeCard);
        if (archivedLink != null) {
            archivedLink.setText(archivedCount == 0 || archiveMode() ? "" : "Archived chats (" + archivedCount + ")");
            archivedLink.setVisibility(archivedCount == 0 || archiveMode() ? View.GONE : View.VISIBLE);
        }
        if (archiveMode() && shown.isEmpty()) { empty.setText("No archived chats."); empty.setVisibility(View.VISIBLE); return; }
        if (!isDefault(this)) empty.setText("Your chats show up here once Messages is your texting app.");
        else if (all.isEmpty()) empty.setText("No chats yet.");
        else if (shown.isEmpty()) empty.setText("Nothing matches that.");
        empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // ---------- setup ----------

    private void buildSetup() {
        setup.removeAllViews();
        if (isDefault(this) || archiveMode()) { setup.setVisibility(View.GONE); return; }
        setup.setVisibility(View.VISIBLE);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        card.setBackground(Ui.panel(this, t.theirs, t.ink));
        TextView cap = Ui.caption(this, "First things first", t);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2); cl.bottomMargin = Ui.dp(this, 10);
        card.addView(cap, cl);
        int fg = t.textOn(t.theirs);
        card.addView(Ui.text(this, "Make Messages your texting app so it can send and receive your texts. Your Samsung or Google Messages app stays installed, and you can switch back any time.", 16, fg));
        TextView go = Ui.pill(this, "Make it my texting app", t.accent, t.ink, t);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2); gl.topMargin = Ui.dp(this, 14);
        card.addView(go, gl);
        go.setOnClickListener(v -> askRole());
        TextView note = Ui.text(this, "If Android says the setting is restricted: tap Open app info, tap the three dots at the top right, tap Allow restricted settings, then come back and try again.", 13, Ui.withAlpha(fg, 0xCC));
        note.setPadding(0, Ui.dp(this, 14), 0, 0);
        card.addView(note);
        TextView info = Ui.pill(this, "Open app info", t.theirs, t.ink, t);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(-2, -2); il.topMargin = Ui.dp(this, 10);
        card.addView(info, il);
        info.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))));
        setup.addView(card);
    }

    private void askRole() {
        RoleManager rm = getSystemService(RoleManager.class);
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS)) startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS), 7);
        else startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 7 && isDefault(this)) { askedPerms = true; askPermissions(); }
    }

    private void askPermissions() {
        List<String> want = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.READ_CONTACTS, Manifest.permission.POST_NOTIFICATIONS,
                Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS, Manifest.permission.SEND_SMS,
                Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.RECEIVE_MMS})
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) want.add(p);
        if (!want.isEmpty()) requestPermissions(want.toArray(new String[0]), 8);
    }

    @Override public void onRequestPermissionsResult(int req, String[] p, int[] r) { Data.forgetNames(); reload(); }

    // ---------- rows ----------

    static String when(android.content.Context c, long ms) {
        Calendar now = Calendar.getInstance(), then = Calendar.getInstance();
        then.setTimeInMillis(ms);
        if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR))
            return android.text.format.DateFormat.getTimeFormat(c).format(then.getTime());
        if (System.currentTimeMillis() - ms < 6 * DateUtils.DAY_IN_MILLIS)
            return then.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault());
        return DateUtils.formatDateTime(c, ms, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH
                | (now.get(Calendar.YEAR) == then.get(Calendar.YEAR) ? DateUtils.FORMAT_NO_YEAR : 0));
    }

    private final class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return shown.get(i).thread; }

        public View getView(int i, View convert, ViewGroup parent) {
            Data.Convo v = shown.get(i);
            android.content.Context c = MainActivity.this;
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(c, 20), Ui.dp(c, 13), Ui.dp(c, 18), Ui.dp(c, 13));
            row.setMinimumHeight(Ui.dp(c, 76));
            int fg = t.onPanel(), dim = Ui.withAlpha(fg, 0x8C);
            row.setBackground(Ui.press(new ColorDrawable(0), fg));
            String title = v.title(c);
            if (!Prefs.circles(c)) { }
            else if (v.group()) {
                FrameLayout ava = new FrameLayout(c);
                TextView a2 = Ui.avatar(c, Data.name(c, v.addresses.get(1)), 34, t, Ui.personColor(t, v.addresses.get(1)));
                TextView a1 = Ui.avatar(c, Data.name(c, v.addresses.get(0)), 34, t, Ui.personColor(t, v.addresses.get(0)));
                ava.addView(a2, Ui.frame(Ui.dp(c, 34), Ui.dp(c, 34), Gravity.END | Gravity.BOTTOM));
                ava.addView(a1, Ui.frame(Ui.dp(c, 34), Ui.dp(c, 34), Gravity.START | Gravity.TOP));
                row.addView(ava, new LinearLayout.LayoutParams(Ui.dp(c, 50), Ui.dp(c, 50)));
            } else {
                String key = v.addresses.isEmpty() ? "" : v.addresses.get(0);
                row.addView(Ui.avatar(c, title, 50, t, Ui.personColor(t, key)));
            }
            boolean bold = v.unread > 0 || v.error;
            LinearLayout mid = new LinearLayout(c);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(Prefs.circles(c) ? Ui.dp(c, 14) : 0, 0, Ui.dp(c, 10), 0);
            TextView nm = Ui.text(c, title, 16, fg);
            nm.setTypeface(bold ? Ui.headline(c) : Ui.medium(c));
            nm.setSingleLine(true); nm.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(nm);
            String snip = v.snippet;
            if (TextUtils.isEmpty(snip)) snip = v.attachment ? "Picture" : "";
            if (v.error) snip = "Didn't send";
            String draft = Extras.draft(c, v.addresses);
            if (draft != null && !v.error) snip = "Draft: " + draft.replaceAll("\\s+", " ").trim();
            TextView sn = Ui.text(c, snip, 14, bold ? fg : dim);
            sn.setTypeface(bold ? Ui.comic(c) : Ui.comicRegular(c));
            sn.setSingleLine(true); sn.setEllipsize(TextUtils.TruncateAt.END);
            sn.setPadding(0, Ui.dp(c, 4), 0, 0);
            mid.addView(sn);
            row.addView(mid, Ui.weight());
            LinearLayout right = new LinearLayout(c);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            TextView tm = Ui.text(c, when(c, v.date), 12, bold ? t.accent : dim);
            tm.setTypeface(Ui.comicRegular(c));
            tm.setSingleLine(true); tm.setLineSpacing(0, 1f);
            if (Extras.muted(c, v.thread)) {
                LinearLayout tl = new LinearLayout(c);
                tl.setGravity(Gravity.CENTER_VERTICAL);
                ImageView mi = new ImageView(c);
                mi.setImageDrawable(new Icon("belloff", dim, Ui.dp(c, 1.7f)));
                mi.setContentDescription("Muted");
                tl.addView(mi, new LinearLayout.LayoutParams(Ui.dp(c, 14), Ui.dp(c, 14)));
                LinearLayout.LayoutParams tml = new LinearLayout.LayoutParams(-2, -2); tml.leftMargin = Ui.dp(c, 4);
                tl.addView(tm, tml);
                right.addView(tl, new LinearLayout.LayoutParams(-2, -2));
            } else right.addView(tm, new LinearLayout.LayoutParams(-2, -2));
            if (v.unread > 0) {
                TextView badge = Ui.text(c, v.unread > 99 ? "99+" : String.valueOf(v.unread), 12, t.textOn(t.accent));
                badge.setTypeface(Ui.headline(c));
                badge.setGravity(Gravity.CENTER);
                badge.setMinWidth(Ui.dp(c, 22));
                badge.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), 0);
                badge.setBackground(Ui.box(t.accent, Ui.dp(c, 11), 0, 0));
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, Ui.dp(c, 22));
                bl.topMargin = Ui.dp(c, 6);
                right.addView(badge, bl);
            }
            row.addView(right);
            boolean on = picked.contains(v.thread);
            if (on) {
                row.setBackground(Ui.press(new ColorDrawable(Ui.withAlpha(t.accent, 0x2E)), fg));
                ImageView ck = new ImageView(c);
                ck.setImageDrawable(new Icon("check", t.textOn(t.accent), Ui.dp(c, 2.4f)));
                ck.setPadding(Ui.dp(c, 5), Ui.dp(c, 5), Ui.dp(c, 5), Ui.dp(c, 5));
                ck.setBackground(Ui.box(t.accent, Ui.dp(c, 13), 0, 0));
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(c, 26), Ui.dp(c, 26));
                cl.leftMargin = Ui.dp(c, 10);
                row.addView(ck, cl);
            }
            row.setOnClickListener(x -> { if (!picked.isEmpty()) togglePick(v); else startActivity(new Intent(MainActivity.this, ChatActivity.class).putExtra("thread", v.thread)); });
            row.setOnLongClickListener(x -> { togglePick(v); return true; });
            SwipeRow sr = new SwipeRow(MainActivity.this, t, row, 0);
            sr.solid = Ui.mix(t.bg, t.panel, 0.77f);
            sr.enabled = picked.isEmpty();
            sr.onSwiped = () -> swipeDelete(v);
            return sr;
        }
    }

    // ---------- picking several, swiping one ----------

    private void togglePick(Data.Convo v) {
        if (!picked.remove(v.thread)) picked.add(v.thread);
        refreshPick();
    }

    private void refreshPick() {
        boolean on = !picked.isEmpty();
        normalBar.setVisibility(on ? View.GONE : View.VISIBLE);
        pickBar.setVisibility(on ? View.VISIBLE : View.GONE);
        fabView.setVisibility(on ? View.GONE : View.VISIBLE);
        buildPins();
        pickCount.setText(picked.size() + " picked");
        boolean anyUnread = false;
        for (Data.Convo c : pickedConvos()) if (c.unread > 0) anyUnread = true;
        pickRead.setVisibility(anyUnread ? View.VISIBLE : View.GONE);
        pickMore.setVisibility(picked.size() == 1 ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    private void endPick() { picked.clear(); refreshPick(); }

    private void selectAll() {
        boolean everything = picked.size() >= shown.size();
        picked.clear();
        if (!everything) for (Data.Convo v : shown) picked.add(v.thread);
        refreshPick();
    }

    private List<Data.Convo> pickedConvos() {
        List<Data.Convo> out = new ArrayList<>();
        for (Data.Convo v : shown) if (picked.contains(v.thread)) out.add(v);
        return out;
    }

    private void deletePicked() {
        List<Data.Convo> del = pickedConvos();
        if (del.isEmpty()) return;
        String head = del.size() == 1 ? "Delete this chat?" : (del.size() == shown.size() ? "Delete all " + del.size() + " chats?" : "Delete " + del.size() + " chats?");
        Ui.confirm(this, t, head, (del.size() == 1 ? "It goes" : "They go") + " to your Deleted folder, where you can put " + (del.size() == 1 ? "it" : "them") + " back for " + Trash.DAYS + " days.", "Delete", () -> {
            for (Data.Convo v : del) hidden.add(v.thread);
            endPick();
            filter();
            bg(() -> { for (Data.Convo v : del) { Trash.addChat(this, v.thread); Notify.cancel(this, v.thread); } ui(() -> { for (Data.Convo v : del) hidden.remove(v.thread); }); });
        });
    }

    private void swipeDelete(Data.Convo v) {
        commitDelete();
        hidden.add(v.thread);
        filter();
        undoBar.setText("Chat deleted  ·  Undo");
        undoBar.setTag(v.thread);
        undoBar.setVisibility(View.VISIBLE);
        android.content.Context app = getApplicationContext();
        pendingDelete = () -> {
            pendingDelete = null;
            undoBar.setVisibility(View.GONE);
            Sender.WORK.execute(() -> { Trash.addChat(app, v.thread); Notify.cancel(app, v.thread); main.post(() -> hidden.remove(v.thread)); });
        };
        main.postDelayed(pendingDelete, 4500);
    }

    private void undo() {
        if (pendingDelete == null) return;
        main.removeCallbacks(pendingDelete);
        pendingDelete = null;
        hidden.remove((Long) undoBar.getTag());
        undoBar.setVisibility(View.GONE);
        filter();
    }

    private void commitDelete() {
        if (pendingDelete == null) return;
        main.removeCallbacks(pendingDelete);
        pendingDelete.run();
    }

    @Override protected void onPause() { super.onPause(); commitDelete(); }

    @Override public void onBackPressed() {
        if (!picked.isEmpty()) endPick();
        else if (search.getText().length() > 0) { search.setText(""); hideKeyboard(search); search.clearFocus(); }
        else super.onBackPressed();
    }

    private void mainMenu() {
        List<String> items = new ArrayList<>(), icons = new ArrayList<>();
        items.add("Mark all as read"); icons.add("read");
        if (!archiveMode()) { items.add("Archived chats"); icons.add("archive"); }
        if (!archiveMode()) { items.add("Deleted"); icons.add("trash"); }
        Ui.choose(this, t, null, items.toArray(new String[0]), icons.toArray(new String[0]), which -> {
            if (items.get(which).equals("Mark all as read")) {
                List<Data.Convo> snap = new ArrayList<>(shown);
                bg(() -> { for (Data.Convo c : snap) if (c.unread > 0) { Data.markRead(this, c.thread); Notify.cancel(this, c.thread); } });
                Toast.makeText(this, "All marked as read", Toast.LENGTH_SHORT).show();
            } else if (items.get(which).equals("Deleted")) startActivity(new Intent(this, DeletedActivity.class));
            else startActivity(new Intent(this, ArchivedActivity.class));
        });
    }

    /** asks how long to keep a chat quiet */
    static void askMute(android.content.Context c, Theme t, long thread) {
        String[] when = {"For 1 hour", "For 8 hours", "For 1 day", "For 1 week", "Until I turn it back on"};
        long[] ms = {3600000L, 8 * 3600000L, 24 * 3600000L, 7 * 24 * 3600000L, Long.MAX_VALUE};
        Ui.choose(c, t, "Mute notifications", when, null, which -> {
            Extras.mute(c, thread, ms[which] == Long.MAX_VALUE ? Long.MAX_VALUE : System.currentTimeMillis() + ms[which]);
            Notify.cancel(c, thread);
            Toast.makeText(c, "Muted " + when[which].toLowerCase(Locale.getDefault()), Toast.LENGTH_SHORT).show();
        });
    }

    private void options(Data.Convo v) {
        List<String> items = new ArrayList<>(), icons = new ArrayList<>();
        if (v.unread > 0) { items.add("Mark as read"); icons.add("check"); }
        if (!v.group()) { items.add("Call"); icons.add("phone"); items.add("Block this number"); icons.add("block"); }
        boolean isPinned = Extras.pinned(this).contains(v.thread);
        if (!archiveMode()) { items.add(isPinned ? "Unpin" : "Pin to the top"); icons.add("pin"); }
        boolean isMuted = Extras.muted(this, v.thread);
        items.add(isMuted ? "Turn notifications back on" : "Mute notifications"); icons.add(isMuted ? "bell" : "belloff");
        items.add(archiveMode() ? "Move out of archive" : "Archive chat"); icons.add(archiveMode() ? "unarchive" : "archive");
        items.add("Delete chat"); icons.add("trash");
        Ui.choose(this, t, v.title(this), items.toArray(new String[0]), icons.toArray(new String[0]), which -> {
            String pick = items.get(which);
            switch (pick) {
                case "Mark as read": bg(() -> { Data.markRead(this, v.thread); Notify.cancel(this, v.thread); }); break;
                case "Pin to the top": Extras.pin(this, v.thread, true); filter(); break;
                case "Unpin": Extras.pin(this, v.thread, false); filter(); break;
                case "Mute notifications": askMute(this, t, v.thread); main.postDelayed(this::filter, 400); break;
                case "Turn notifications back on": Extras.mute(this, v.thread, 0); filter(); break;
                case "Archive chat": Extras.archive(this, v.thread, true); filter(); Toast.makeText(this, "Archived", Toast.LENGTH_SHORT).show(); break;
                case "Move out of archive": Extras.archive(this, v.thread, false); filter(); break;
                case "Call": startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", v.addresses.get(0), null))); break;
                case "Block this number": ChatActivity.block(this, t, v.addresses.get(0)); break;
                default:
                    Ui.confirm(this, t, "Delete this chat?", "It goes to your Deleted folder, where you can put it back for " + Trash.DAYS + " days.", "Delete",
                            () -> bg(() -> { Trash.addChat(this, v.thread); Notify.cancel(this, v.thread); }));
            }
        });
    }

}
