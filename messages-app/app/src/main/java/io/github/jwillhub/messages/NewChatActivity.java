package io.github.jwillhub.messages;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.telephony.PhoneNumberUtils;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Pick one person for a text, or several for a group chat. */
public final class NewChatActivity extends Base {
    private static final class Person { String name, number, label; }
    private final List<Person> contacts = new ArrayList<>(), shown = new ArrayList<>();
    private final ArrayList<String> picked = new ArrayList<>();
    private EditText to;
    private LinearLayout chips;
    private HorizontalScrollView chipScroll;
    private TextView start, empty;
    private final Adapter adapter = new Adapter();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(t.bg);
        Ui.fitInsets(col, 16);

        LinearLayout bar = Ui.bar(this, t);
        ImageView back = Ui.barIcon(this, "back", t.accentOnInk(), "Back");
        bar.addView(back);
        back.setOnClickListener(v -> finish());
        TextView title = Ui.title(this, "New chat", 30, t.accentOnInk());
        title.setPadding(Ui.dp(this, 4), Ui.dp(this, 3), 0, 0);
        bar.addView(title, Ui.weight());
        LinearLayout box = Ui.joinedBox(this, t);
        col.addView(box, new LinearLayout.LayoutParams(-1, 0, 1f));
        bar.setBackgroundColor(t.ink);
        box.addView(bar);

        // TO: box with chips for each person picked
        LinearLayout toBox = new LinearLayout(this);
        toBox.setOrientation(LinearLayout.VERTICAL);
        toBox.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        toBox.setBackground(Ui.box(t.theirs, Ui.dp(this, 22), t.ink, Ui.dp(this, 3)));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2); tlp.topMargin = Ui.dp(this, 12); tlp.leftMargin = Ui.dp(this, 12); tlp.rightMargin = Ui.dp(this, 12);
        box.addView(toBox, tlp);
        chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this);
        chipScroll.addView(chips);
        toBox.addView(chipScroll);
        chipScroll.setVisibility(View.GONE);
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        int fg = t.textOn(t.theirs);
        TextView lab = Ui.title(this, "To:", 20, fg);
        line.addView(lab);
        to = new EditText(this);
        to.setHint("Name or number");
        to.setTypeface(Ui.comic(this)); to.setTextSize(17);
        to.setTextColor(fg); to.setHintTextColor(Ui.withAlpha(fg, 0x8C));
        to.setBackground(null); to.setSingleLine(true);
        Ui.selection(to, t, t.theirs);
        to.setImeOptions(EditorInfo.IME_ACTION_DONE);
        to.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), 0, Ui.dp(this, 8));
        line.addView(to, Ui.weight());
        toBox.addView(line);
        to.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            public void onTextChanged(CharSequence s, int a, int b2, int c) { }
            public void afterTextChanged(Editable e) { filter(); }
        });
        to.setOnEditorActionListener((v, a, e) -> { String n = to.getText().toString().trim(); if (looksLikeNumber(n)) add(n); return true; });

        FrameLayout panel = new FrameLayout(this);
        panel.setPadding(Ui.dp(this, 3), Ui.dp(this, 2), Ui.dp(this, 3), Ui.dp(this, 3));
        box.addView(panel, new LinearLayout.LayoutParams(-1, 0, 1f));
        ListView list = new ListView(this);
        list.setDivider(new ColorDrawable(0)); list.setDividerHeight(Ui.dp(this, 8));
        list.setSelector(new ColorDrawable(0)); list.setClipToPadding(false);
        list.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        list.setAdapter(adapter);
        panel.addView(list, new FrameLayout.LayoutParams(-1, -1));
        empty = Ui.text(this, "", 16, t.textOn(t.panel));
        empty.setGravity(Gravity.CENTER); empty.setPadding(Ui.dp(this, 30), 0, Ui.dp(this, 30), 0);
        panel.addView(empty, Ui.frame(-1, -2, Gravity.CENTER));

        start = Ui.pill(this, "Start chat", t.accent, t.ink, t);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2); slp.topMargin = Ui.dp(this, 12);
        col.addView(start, slp);
        start.setVisibility(View.GONE);
        start.setOnClickListener(v -> go());

        setContentView(col);
        to.requestFocus();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        loadContacts();
    }

    static boolean looksLikeNumber(String s) {
        String d = s.replaceAll("[^0-9+]", "");
        return d.replace("+", "").length() >= 3 && s.matches("[0-9+()\\-. ]+");
    }

    private void loadContacts() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 5);
            filter();
            return;
        }
        bg(() -> {
            List<Person> got = new ArrayList<>();
            try (Cursor q = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER,
                            ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.LABEL},
                    null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC")) {
                List<String> seen = new ArrayList<>();
                while (q != null && q.moveToNext()) {
                    Person p = new Person();
                    p.name = q.getString(0); p.number = q.getString(1);
                    if (p.number == null) continue;
                    String norm = (p.name + "|" + p.number.replaceAll("[^0-9]", ""));
                    if (seen.contains(norm)) continue;
                    seen.add(norm);
                    p.label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(getResources(), q.getInt(2), q.getString(3)).toString();
                    got.add(p);
                }
            } catch (Exception ignored) { }
            ui(() -> { contacts.clear(); contacts.addAll(got); filter(); });
        });
    }

    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) { if (g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) loadContacts(); }

    private void filter() {
        shown.clear();
        String q = to.getText().toString().trim().toLowerCase(Locale.ROOT);
        String digits = q.replaceAll("[^0-9]", "");
        if (looksLikeNumber(q)) { Person p = new Person(); p.name = null; p.number = to.getText().toString().trim(); shown.add(p); }
        for (Person p : contacts) {
            if (q.isEmpty() || p.name != null && p.name.toLowerCase(Locale.ROOT).contains(q)
                    || (digits.length() >= 2 && p.number.replaceAll("[^0-9]", "").contains(digits))) shown.add(p);
        }
        adapter.notifyDataSetChanged();
        if (shown.isEmpty()) {
            empty.setText(checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED
                    ? "Type a phone number above.\nAllow contacts to pick people by name." : "No one by that name. Type a phone number instead.");
            empty.setVisibility(View.VISIBLE);
        } else empty.setVisibility(View.GONE);
    }

    private void add(String number) {
        for (String n : picked) if (PhoneNumberUtils.compare(n, number)) return;
        picked.add(number);
        to.setText("");
        drawChips();
    }

    private void drawChips() {
        chips.removeAllViews();
        for (String n : picked) {
            TextView chip = Ui.title(this, Data.name(this, n) + "  ×", 17, t.textOn(t.mine));
            chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 5));
            chip.setBackground(Ui.box(t.mine, Ui.dp(this, 16), t.ink, Ui.dp(this, 2.5f)));
            chip.setContentDescription("Remove " + Data.name(this, n));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.rightMargin = Ui.dp(this, 8); lp.topMargin = Ui.dp(this, 4);
            chips.addView(chip, lp);
            chip.setOnClickListener(v -> { picked.remove(n); drawChips(); });
        }
        chipScroll.setVisibility(picked.isEmpty() ? View.GONE : View.VISIBLE);
        start.setVisibility(picked.isEmpty() ? View.GONE : View.VISIBLE);
        start.setText(picked.size() > 1 ? "Start group chat (" + picked.size() + ")" : "Start chat");
        chipScroll.post(() -> chipScroll.fullScroll(View.FOCUS_RIGHT));
    }

    private void go() {
        String typed = to.getText().toString().trim();
        if (looksLikeNumber(typed)) add(typed);
        if (picked.isEmpty()) return;
        Intent next = new Intent(this, ChatActivity.class).putStringArrayListExtra("to", picked);
        if (getIntent().getStringExtra(Intent.EXTRA_TEXT) != null) next.putExtra(Intent.EXTRA_TEXT, getIntent().getStringExtra(Intent.EXTRA_TEXT));
        if (getIntent().getStringExtra("share_pic") != null) next.putExtra("share_pic", getIntent().getStringExtra("share_pic"));
        startActivity(next);
        finish();
    }

    private final class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View cv, ViewGroup parent) {
            Person p = shown.get(i);
            LinearLayout row = new LinearLayout(NewChatActivity.this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pad = Ui.dp(NewChatActivity.this, 10);
            row.setPadding(pad, pad, pad + Ui.dp(NewChatActivity.this, 4), pad);
            row.setBackground(Ui.press(Ui.box(t.theirs, Ui.dp(NewChatActivity.this, 14), t.ink, Ui.dp(NewChatActivity.this, 3)), t.ink));
            int fg = t.textOn(t.theirs);
            String nm = p.name == null ? "Text " + Data.pretty(p.number) : p.name;
            if (p.name == null) {
                ImageView ic = Ui.iconButton(NewChatActivity.this, "pencil", t.accent, t.ink, t.textOn(t.accent), 44, null);
                row.addView(ic);
            } else row.addView(Ui.avatar(NewChatActivity.this, nm, 44, t, Ui.personColor(t, p.number)));
            LinearLayout mid = new LinearLayout(NewChatActivity.this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(Ui.dp(NewChatActivity.this, 12), 0, 0, 0);
            TextView a = Ui.title(NewChatActivity.this, nm, 20, fg);
            a.setSingleLine(true); a.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(a);
            if (p.name != null) {
                TextView n = Ui.text(NewChatActivity.this, Data.pretty(p.number) + (p.label != null ? "  ·  " + p.label : ""), 14, Ui.withAlpha(fg, 0xB3));
                n.setPadding(0, Ui.dp(NewChatActivity.this, 3), 0, 0);
                mid.addView(n);
            }
            row.addView(mid, Ui.weight());
            boolean on = false;
            for (String x : picked) if (PhoneNumberUtils.compare(x, p.number)) on = true;
            if (on) {
                ImageView ck = new ImageView(NewChatActivity.this);
                ck.setImageDrawable(new Icon("check", fg, Ui.dp(NewChatActivity.this, 3)));
                row.addView(ck, new LinearLayout.LayoutParams(Ui.dp(NewChatActivity.this, 26), Ui.dp(NewChatActivity.this, 26)));
            }
            row.setOnClickListener(v -> {
                boolean already = false;
                for (String x : new ArrayList<>(picked)) if (PhoneNumberUtils.compare(x, p.number)) { picked.remove(x); already = true; }
                if (already) drawChips(); else add(p.number);
                filter();
            });
            return row;
        }
    }
}
