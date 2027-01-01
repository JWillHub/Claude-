package io.github.jwillhub.messages;

import android.Manifest;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.ColorDrawable;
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

/** The chat list: every conversation as a comic panel, newest first. */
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

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Notify.channel(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(t.panel);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        Ui.fullScreen(col, t);

        // one box: the dark header strip on top, the chat panel right under it, one shared outline
        LinearLayout box = Ui.joinedBox(this, t);
        col.addView(box, new LinearLayout.LayoutParams(-1, 0, 1f));

        // header
        LinearLayout bar = Ui.bar(this, t);
        if (archiveMode()) {
            ImageView back = Ui.barIcon(this, "back", t.accentOnInk(), "Back");
            bar.addView(back);
            back.setOnClickListener(v -> finish());
        }
        TextView name = Ui.title(this, archiveMode() ? "Archived" : "Messages", 32, t.accentOnInk());
        name.setPadding(Ui.dp(this, archiveMode() ? 4 : 10), Ui.dp(this, 2), 0, 0);
        bar.addView(name, Ui.weight());
        ImageView find = Ui.barIcon(this, "search", t.accentOnInk(), "Search");
        ImageView gear = Ui.barIcon(this, "sliders", t.accentOnInk(), "Settings");
        ImageView menu = Ui.barIcon(this, "more", t.accentOnInk(), "More");
        bar.addView(find); bar.addView(gear); bar.addView(menu);
        menu.setOnClickListener(v -> mainMenu());
        bar.setBackgroundColor(t.ink);
        box.addView(bar);
        normalBar = bar;
        int acc = t.accentOnInk();
        pickBar = Ui.bar(this, t);
        ImageView done = Ui.barIcon(this, "close", acc, "Stop picking");
        pickBar.addView(done);
        done.setOnClickListener(v -> endPick());
        pickCount = Ui.title(this, "", 28, acc);
        pickCount.setPadding(Ui.dp(this, 4), Ui.dp(this, 3), 0, 0);
        pickBar.addView(pickCount, Ui.weight());
        ImageView all = Ui.barIcon(this, "selectall", acc, "Select all");
        pickRead = Ui.barIcon(this, "read", acc, "Mark as read");
        pickMore = Ui.barIcon(this, "more", acc, "More");
        ImageView trash = Ui.barIcon(this, "trash", acc, "Delete");
        ImageView arch = Ui.barIcon(this, archiveMode() ? "unarchive" : "archive", acc, archiveMode() ? "Move out of archive" : "Archive");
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
        pickBar.setBackgroundColor(t.ink);
        box.addView(pickBar);
        find.setOnClickListener(v -> toggleSearch());
        gear.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));

        // search box
        searchRow = new LinearLayout(this);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10), 0);
        searchRow.setVisibility(View.GONE);
        search = field("Find a chat or a word...");
        searchRow.addView(search, Ui.weight());
        ImageView close = Ui.iconButton(this, "close", t.theirs, t.ink, t.textOn(t.theirs), 50, "Close search");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(this, 50), Ui.dp(this, 50)); clp.leftMargin = Ui.dp(this, 10);
        searchRow.addView(close, clp);
        close.setOnClickListener(v -> toggleSearch());
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            public void onTextChanged(CharSequence s, int a, int b2, int c) { }
            public void afterTextChanged(Editable e) { runSearch(); }
        });
        box.addView(searchRow);

        // setup card, only until Comic is the texting app
        setup = new LinearLayout(this);
        setup.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2); slp.topMargin = Ui.dp(this, 12); slp.leftMargin = Ui.dp(this, 10); slp.rightMargin = Ui.dp(this, 10);
        box.addView(setup, slp);

        // the big panel that holds the list
        FrameLayout panel = new FrameLayout(this);
        box.addView(panel, new LinearLayout.LayoutParams(-1, 0, 1f));
        list = new ListView(this);
        list.setDivider(new ColorDrawable(0)); list.setDividerHeight(Ui.dp(this, 10));
        list.setSelector(new ColorDrawable(0));
        list.setClipToPadding(false);
        list.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 96));
        list.setAdapter(adapter);
        list.setVerticalScrollBarEnabled(false);
        panel.addView(list, new FrameLayout.LayoutParams(-1, -1));
        panel.setPadding(Ui.dp(this, 3), 0, Ui.dp(this, 3), Ui.dp(this, 3));
        empty = Ui.text(this, "", 17, t.textOn(t.panel));
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(Ui.dp(this, 30), 0, Ui.dp(this, 30), 0);
        panel.addView(empty, Ui.frame(-1, -2, Gravity.CENTER));

        // NEW button
        LinearLayout fab = new LinearLayout(this);
        fab.setGravity(Gravity.CENTER);
        fab.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 22), 0);
        fab.setBackground(Ui.press(Ui.box(t.accent, Ui.dp(this, 32), t.ink, Ui.dp(this, 3)), t.ink));
        fab.setElevation(Ui.dp(this, 4));
        ImageView pen = new ImageView(this);
        pen.setImageDrawable(new Icon("pencil", t.textOn(t.accent), Ui.dp(this, 2.6f)));
        fab.addView(pen, new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26)));
        TextView nw = Ui.title(this, "New", 26, t.textOn(t.accent));
        nw.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), 0, 0);
        fab.addView(nw);
        fab.setContentDescription("New chat");
        fab.setRotation(-2f);
        FrameLayout.LayoutParams flp = Ui.frame(-2, Ui.dp(this, 64), Gravity.END | Gravity.BOTTOM);
        flp.rightMargin = Ui.dp(this, 18); flp.bottomMargin = Ui.dp(this, 18);
        panel.addView(fab, flp);
        fabView = fab;
        undoBar = Ui.title(this, "", 18, t.textOn(t.accent));
        undoBar.setGravity(Gravity.CENTER);
        undoBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 8));
        undoBar.setBackground(Ui.press(Ui.box(t.accent, Ui.dp(this, 22), t.ink, Ui.dp(this, 3)), t.ink));
        undoBar.setElevation(Ui.dp(this, 6));
        FrameLayout.LayoutParams ul = Ui.frame(-2, -2, Gravity.BOTTOM | Gravity.START); ul.bottomMargin = Ui.dp(this, 24); ul.leftMargin = Ui.dp(this, 16);
        panel.addView(undoBar, ul);
        undoBar.setVisibility(View.GONE);
        undoBar.setOnClickListener(v -> undo());
        fab.setOnClickListener(v -> startActivity(new Intent(this, NewChatActivity.class)));
        if (archiveMode()) fab.setVisibility(View.GONE);

        // "Archived chats" link at the end of the list
        archivedLink = Ui.title(this, "", 17, t.onPanel());
        archivedLink.setGravity(Gravity.CENTER);
        archivedLink.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 16));
        archivedLink.setOnClickListener(v -> startActivity(new Intent(this, ArchivedActivity.class)));
        list.addFooterView(archivedLink, null, true);

        setContentView(root);
    }

    EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setTypeface(Ui.comic(this)); e.setTextSize(16);
        int fg = t.textOn(t.theirs);
        e.setTextColor(fg); e.setHintTextColor(Ui.withAlpha(fg, 0x99));
        e.setSingleLine(true); e.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        e.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        e.setMinHeight(Ui.dp(this, 50));
        Ui.selection(e, t, t.theirs);
        e.setBackground(Ui.box(t.theirs, Ui.dp(this, 25), t.ink, Ui.dp(this, 3)));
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

    private void toggleSearch() {
        boolean open = searchRow.getVisibility() != View.VISIBLE;
        searchRow.setVisibility(open ? View.VISIBLE : View.GONE);
        if (open) { search.requestFocus(); getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(search, 0); }
        else { search.setText(""); hideKeyboard(search); }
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
        if (archivedLink != null) {
            archivedLink.setText(archivedCount == 0 || archiveMode() ? "" : "Archived chats (" + archivedCount + ")");
            archivedLink.setVisibility(archivedCount == 0 || archiveMode() ? View.GONE : View.VISIBLE);
        }
        if (archiveMode() && shown.isEmpty()) { empty.setText("No archived chats."); empty.setVisibility(View.VISIBLE); return; }
        if (!isDefault(this)) empty.setText("Your chats show up here once Messages is your texting app.");
        else if (all.isEmpty()) empty.setText("No chats yet.\nTap NEW to start one.");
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
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pad = Ui.dp(MainActivity.this, 12);
            row.setPadding(pad, pad, pad, pad);
            row.setBackground(Ui.press(Ui.box(t.theirs, Ui.dp(MainActivity.this, 16), t.ink, Ui.dp(MainActivity.this, 3)), t.ink));
            int fg = t.textOn(t.theirs);
            String title = v.title(MainActivity.this);
            if (!Prefs.circles(MainActivity.this)) { }
            else if (v.group()) {
                FrameLayout ava = new FrameLayout(MainActivity.this);
                TextView a2 = Ui.avatar(MainActivity.this, Data.name(MainActivity.this, v.addresses.get(1)), 34, t, Ui.personColor(t, v.addresses.get(1)));
                TextView a1 = Ui.avatar(MainActivity.this, Data.name(MainActivity.this, v.addresses.get(0)), 34, t, Ui.personColor(t, v.addresses.get(0)));
                ava.addView(a2, Ui.frame(Ui.dp(MainActivity.this, 34), Ui.dp(MainActivity.this, 34), Gravity.END | Gravity.BOTTOM));
                ava.addView(a1, Ui.frame(Ui.dp(MainActivity.this, 34), Ui.dp(MainActivity.this, 34), Gravity.START | Gravity.TOP));
                row.addView(ava, new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, 50), Ui.dp(MainActivity.this, 50)));
            } else {
                String key = v.addresses.isEmpty() ? "" : v.addresses.get(0);
                row.addView(Ui.avatar(MainActivity.this, title, 50, t, Ui.personColor(t, key)));
            }
            LinearLayout mid = new LinearLayout(MainActivity.this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(Prefs.circles(MainActivity.this) ? Ui.dp(MainActivity.this, 12) : Ui.dp(MainActivity.this, 4), 0, Ui.dp(MainActivity.this, 8), 0);
            TextView nm = Ui.title(MainActivity.this, title, 22, fg);
            nm.setSingleLine(true); nm.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(nm);
            String snip = v.snippet;
            if (TextUtils.isEmpty(snip)) snip = v.attachment ? "Picture" : "";
            if (v.error) snip = "Didn't send. Open to try again.";
            String draft = Extras.draft(MainActivity.this, v.addresses);
            if (draft != null && !v.error) snip = "Draft: " + draft.replaceAll("\\s+", " ").trim();
            TextView sn = Ui.text(MainActivity.this, snip, 15, v.unread > 0 || v.error ? fg : Ui.withAlpha(fg, 0xB3));
            if (v.unread == 0 && !v.error) sn.setTypeface(Ui.comicRegular(MainActivity.this));
            sn.setMaxLines(2); sn.setEllipsize(TextUtils.TruncateAt.END);
            sn.setPadding(0, Ui.dp(MainActivity.this, 4), 0, 0);
            mid.addView(sn);
            row.addView(mid, Ui.weight());
            LinearLayout right = new LinearLayout(MainActivity.this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            TextView tm = Ui.text(MainActivity.this, when(MainActivity.this, v.date), 12, Ui.withAlpha(fg, 0xB3));
            if (Extras.muted(MainActivity.this, v.thread)) {
                LinearLayout tl = new LinearLayout(MainActivity.this);
                tl.setGravity(Gravity.CENTER_VERTICAL);
                ImageView mi = new ImageView(MainActivity.this);
                mi.setImageDrawable(new Icon("belloff", Ui.withAlpha(fg, 0xB3), Ui.dp(MainActivity.this, 2)));
                mi.setContentDescription("Muted");
                tl.addView(mi, new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, 15), Ui.dp(MainActivity.this, 15)));
                LinearLayout.LayoutParams tml = new LinearLayout.LayoutParams(-2, -2); tml.leftMargin = Ui.dp(MainActivity.this, 4);
                tl.addView(tm, tml);
                right.addView(tl);
            } else right.addView(tm);
            if (v.unread > 0) {
                TextView badge = Ui.title(MainActivity.this, v.unread > 99 ? "99+" : String.valueOf(v.unread), 15, t.textOn(t.accent));
                badge.setGravity(Gravity.CENTER);
                badge.setBackground(new Burst(t.accent, t.ink, Ui.dp(MainActivity.this, 2)));
                badge.setPadding(0, Ui.dp(MainActivity.this, 2), 0, 0);
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, v.unread > 9 ? 42 : 36), Ui.dp(MainActivity.this, 36));
                bl.topMargin = Ui.dp(MainActivity.this, 4);
                right.addView(badge, bl);
            }
            row.addView(right);
            boolean on = picked.contains(v.thread);
            if (on) {
                row.setBackground(Ui.press(Ui.box(Ui.mix(t.theirs, t.accent, 0.45f), Ui.dp(MainActivity.this, 16), t.ink, Ui.dp(MainActivity.this, 3)), t.ink));
                ImageView ck = new ImageView(MainActivity.this);
                ck.setImageDrawable(new Icon("check", t.textOn(t.accent), Ui.dp(MainActivity.this, 3)));
                ck.setPadding(Ui.dp(MainActivity.this, 5), Ui.dp(MainActivity.this, 5), Ui.dp(MainActivity.this, 5), Ui.dp(MainActivity.this, 5));
                ck.setBackground(Ui.box(t.accent, Ui.dp(MainActivity.this, 15), t.ink, Ui.dp(MainActivity.this, 2.5f)));
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, 30), Ui.dp(MainActivity.this, 30));
                cl.leftMargin = Ui.dp(MainActivity.this, 8);
                row.addView(ck, cl);
            }
            row.setOnClickListener(x -> { if (!picked.isEmpty()) togglePick(v); else startActivity(new Intent(MainActivity.this, ChatActivity.class).putExtra("thread", v.thread)); });
            row.setOnLongClickListener(x -> { togglePick(v); return true; });
            SwipeRow sr = new SwipeRow(MainActivity.this, t, row, 0);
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

    @Override public void onBackPressed() { if (!picked.isEmpty()) endPick(); else super.onBackPressed(); }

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
        boolean isMuted = Extras.muted(this, v.thread);
        items.add(isMuted ? "Turn notifications back on" : "Mute notifications"); icons.add(isMuted ? "bell" : "belloff");
        items.add(archiveMode() ? "Move out of archive" : "Archive chat"); icons.add(archiveMode() ? "unarchive" : "archive");
        items.add("Delete chat"); icons.add("trash");
        Ui.choose(this, t, v.title(this), items.toArray(new String[0]), icons.toArray(new String[0]), which -> {
            String pick = items.get(which);
            switch (pick) {
                case "Mark as read": bg(() -> { Data.markRead(this, v.thread); Notify.cancel(this, v.thread); }); break;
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
