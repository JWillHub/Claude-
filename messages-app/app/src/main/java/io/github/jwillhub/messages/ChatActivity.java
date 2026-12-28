package io.github.jwillhub.messages;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.BlockedNumberContract;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.text.util.Linkify;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AbsListView;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** One conversation, drawn as a comic strip: their balloons on the left, yours on the right. */
public final class ChatActivity extends Base {
    private long thread = -1;
    private List<String> people = new ArrayList<>();
    private final List<Object> items = new ArrayList<>();
    private final Set<String> expanded = new HashSet<>();
    private ListView list;
    private TextView nameView, empty;
    private ImageView call;
    private EditText input;
    private LinearLayout attachRow;
    private ImageView attachThumb;
    private Uri picture;
    private boolean firstLoad = true;
    private final java.util.LinkedHashSet<String> picked = new java.util.LinkedHashSet<>();
    private final Set<String> hidden = new HashSet<>();
    private List<Data.Msg> lastMsgs = new ArrayList<>();
    private LinearLayout normalBar, pickBar;
    private TextView pickCount, undoBar;
    private ImageView pickCopy, pickMore;
    private Runnable pendingDelete;
    /** texts just sent, shown right away until the phone's message store has them */
    private final List<Data.Msg> sending = new ArrayList<>();
    private static long localId = -1;
    private int bubbleMax;
    private final Adapter adapter = new Adapter();
    private static final LruCache<String, Bitmap> PICS = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    private static final class Day { final String label; Day(String l) { label = l; } }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        bubbleMax = Math.round((getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 70)) * 0.8f);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(t.bg);
        Ui.fitInsets(col, 16);

        // header strip, like the mockup: back, NAME, "Episode: Today"
        LinearLayout bar = Ui.bar(this, t);
        int acc = t.accentOnInk();
        ImageView back = Ui.barIcon(this, "back", acc, "Back");
        bar.addView(back);
        back.setOnClickListener(v -> leave());
        nameView = Ui.title(this, "", 30, acc);
        nameView.setSingleLine(true); nameView.setEllipsize(TextUtils.TruncateAt.END);
        nameView.setPadding(Ui.dp(this, 4), Ui.dp(this, 3), Ui.dp(this, 8), 0);
        bar.addView(nameView, Ui.weight());
        call = Ui.barIcon(this, "phone", acc, "Call");
        call.setVisibility(View.GONE);
        bar.addView(call);
        call.setOnClickListener(v -> { if (people.size() == 1) dial(people.get(0)); });
        ImageView more = Ui.barIcon(this, "more", acc, "More");
        bar.addView(more);
        more.setOnClickListener(v -> menu());
        LinearLayout box = Ui.joinedBox(this, t);
        col.addView(box, new LinearLayout.LayoutParams(-1, 0, 1f));
        bar.setBackgroundColor(t.ink);
        box.addView(bar);
        normalBar = bar;

        // the strip that replaces it while texts are picked
        pickBar = Ui.bar(this, t);
        ImageView done = Ui.barIcon(this, "close", acc, "Stop picking");
        pickBar.addView(done);
        done.setOnClickListener(v -> endPick());
        pickCount = Ui.title(this, "", 28, acc);
        pickCount.setPadding(Ui.dp(this, 4), Ui.dp(this, 3), 0, 0);
        pickBar.addView(pickCount, Ui.weight());
        ImageView all = Ui.barIcon(this, "selectall", acc, "Select all");
        pickCopy = Ui.barIcon(this, "copy", acc, "Copy text");
        pickMore = Ui.barIcon(this, "more", acc, "More");
        ImageView trash = Ui.barIcon(this, "trash", acc, "Delete");
        pickBar.addView(all); pickBar.addView(pickCopy); pickBar.addView(pickMore); pickBar.addView(trash);
        all.setOnClickListener(v -> selectAll());
        pickCopy.setOnClickListener(v -> { Data.Msg m = onlyPicked(); if (m != null && m.body != null) { getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("text", m.body)); Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show(); endPick(); } });
        pickMore.setOnClickListener(v -> { Data.Msg m = onlyPicked(); if (m != null) { endPick(); options(m); } });
        trash.setOnClickListener(v -> deletePicked());
        pickBar.setVisibility(View.GONE);
        pickBar.setBackgroundColor(t.ink);
        box.addView(pickBar);

        // the panel the strip sits in
        FrameLayout panel = new FrameLayout(this);
        panel.setPadding(Ui.dp(this, 3), 0, Ui.dp(this, 3), Ui.dp(this, 3));
        box.addView(panel, new LinearLayout.LayoutParams(-1, 0, 1f));
        list = new ListView(this);
        list.setStackFromBottom(true);
        list.setTranscriptMode(AbsListView.TRANSCRIPT_MODE_NORMAL);
        list.setDivider(new ColorDrawable(0)); list.setDividerHeight(0);
        list.setSelector(new ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        list.setPadding(Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 8));
        list.setAdapter(adapter);
        panel.addView(list, new FrameLayout.LayoutParams(-1, -1));
        empty = Ui.caption(this, "Start the story...", t);
        panel.addView(empty, Ui.frame(-2, -2, Gravity.CENTER));
        empty.setVisibility(View.GONE);
        undoBar = Ui.title(this, "", 18, t.textOn(t.accent));
        undoBar.setGravity(Gravity.CENTER);
        undoBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 8));
        undoBar.setBackground(Ui.press(Ui.box(t.accent, Ui.dp(this, 22), t.ink, Ui.dp(this, 3)), t.ink));
        undoBar.setElevation(Ui.dp(this, 4));
        FrameLayout.LayoutParams ul = Ui.frame(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); ul.bottomMargin = Ui.dp(this, 14);
        panel.addView(undoBar, ul);
        undoBar.setVisibility(View.GONE);
        undoBar.setOnClickListener(v -> undo());

        // picture waiting to be sent
        attachRow = new LinearLayout(this);
        attachRow.setGravity(Gravity.CENTER_VERTICAL);
        attachRow.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        attachRow.setBackground(Ui.panel(this, t.theirs, t.ink));
        attachThumb = new ImageView(this);
        attachThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clipRound(attachThumb, Ui.dp(this, 8));
        attachRow.addView(attachThumb, new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));
        TextView al = Ui.text(this, "Picture ready to send", 15, t.textOn(t.theirs));
        al.setPadding(Ui.dp(this, 12), 0, 0, 0);
        attachRow.addView(al, Ui.weight());
        ImageView rm = Ui.iconButton(this, "close", t.theirs, t.ink, t.textOn(t.theirs), 40, "Remove picture");
        attachRow.addView(rm);
        rm.setOnClickListener(v -> setPicture(null));
        attachRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2); alp.topMargin = Ui.dp(this, 10);
        col.addView(attachRow, alp);

        // typing row: photo, "Say it...", send
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2); rlp.topMargin = Ui.dp(this, 12);
        col.addView(row, rlp);
        ImageView photo = Ui.iconButton(this, "photo", t.theirs, t.ink, t.textOn(t.theirs), 50, "Add a picture");
        row.addView(photo);
        photo.setOnClickListener(v -> pickPicture());
        input = new EditText(this);
        input.setHint("Say it...");
        input.setTypeface(Ui.comic(this)); input.setTextSize(Prefs.textSp(this) - 1);
        int fg = t.textOn(t.theirs);
        input.setTextColor(fg); input.setHintTextColor(Ui.withAlpha(fg, 0x8C));
        input.setBackground(Ui.box(t.theirs, Ui.dp(this, 25), t.ink, Ui.dp(this, 3)));
        input.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12));
        input.setMinHeight(Ui.dp(this, 50)); input.setMaxLines(6);
        Ui.selection(input, t, t.theirs);
        input.setInputType(EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_FLAG_CAP_SENTENCES | EditorInfo.TYPE_TEXT_FLAG_AUTO_CORRECT
                | (Prefs.enterSends(this) ? 0 : EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE));
        if (Prefs.enterSends(this)) {
            input.setImeOptions(EditorInfo.IME_ACTION_SEND);
            input.setOnEditorActionListener((v, a, e) -> { if (a == EditorInfo.IME_ACTION_SEND || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) { send(); return true; } return false; });
        }
        LinearLayout.LayoutParams ilp = Ui.weight(); ilp.leftMargin = Ui.dp(this, 10); ilp.rightMargin = Ui.dp(this, 10);
        row.addView(input, ilp);
        ImageView sendBtn = Ui.iconButton(this, "send", t.mine, t.ink, t.textOn(t.mine), 50, "Send");
        row.addView(sendBtn);
        sendBtn.setOnClickListener(v -> send());
        setContentView(col);
        open(getIntent());
    }

    @Override protected void onNewIntent(Intent in) { super.onNewIntent(in); setIntent(in); firstLoad = true; open(in); }

    private void open(Intent in) {
        thread = in.getLongExtra("thread", -1);
        List<String> to = new ArrayList<>();
        if (in.getStringArrayListExtra("to") != null) to.addAll(in.getStringArrayListExtra("to"));
        if (thread < 0 && in.getData() != null) to.addAll(RespondService.recipients(in.getData()));
        String prefill = in.getStringExtra("sms_body");
        if (prefill == null) prefill = in.getStringExtra(Intent.EXTRA_TEXT);
        if (prefill == null && in.getData() != null) {
            String q = in.getData().getEncodedQuery();
            if (q != null && q.startsWith("body=")) prefill = Uri.decode(q.substring(5));
        }
        if (prefill != null) { input.setText(prefill); input.setSelection(input.length()); }
        final List<String> want = to;
        bg(() -> {
            long th = thread;
            List<String> who = want;
            if (th < 0 && !who.isEmpty()) th = Data.threadFor(this, who);
            if (th >= 0 && who.isEmpty()) who = Data.threadAddresses(this, th);
            long fth = th; List<String> fwho = who;
            String title = Data.title(this, who);
            ui(() -> { thread = fth; people = fwho; nameView.setText(title); call.setVisibility(fwho.size() == 1 ? View.VISIBLE : View.GONE); onResumeThread(); load(); });
        });
    }

    @Override protected void onResume() { super.onResume(); onResumeThread(); }

    private void onResumeThread() {
        if (thread < 0) return;
        Notify.showing = thread;
        long th = thread;
        bg(() -> { Data.markRead(this, th); Notify.cancel(this, th); });
    }

    @Override protected void onPause() { super.onPause(); Notify.showing = -1; commitDelete(); }

    @Override public void onBackPressed() { if (!picked.isEmpty()) endPick(); else leave(); }

    /** a chat opened from a notification has no chat list under it, so Back would close the app: open the list instead */
    private void leave() {
        if (isTaskRoot()) startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    // ---------- picking several, swiping one ----------

    private void togglePick(Data.Msg m) {
        if (!picked.remove(m.key())) picked.add(m.key());
        refreshPick();
    }

    private void refreshPick() {
        boolean on = !picked.isEmpty();
        normalBar.setVisibility(on ? View.GONE : View.VISIBLE);
        pickBar.setVisibility(on ? View.VISIBLE : View.GONE);
        pickCount.setText(picked.size() + " picked");
        Data.Msg one = onlyPicked();
        pickCopy.setVisibility(one != null && !TextUtils.isEmpty(one.body) ? View.VISIBLE : View.GONE);
        pickMore.setVisibility(one != null ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    private void endPick() { picked.clear(); refreshPick(); }

    private void selectAll() {
        boolean everything = true;
        for (Object o : items) if (o instanceof Data.Msg && !picked.contains(((Data.Msg) o).key())) everything = false;
        if (everything) picked.clear();
        else for (Object o : items) if (o instanceof Data.Msg) picked.add(((Data.Msg) o).key());
        refreshPick();
    }

    private Data.Msg onlyPicked() {
        if (picked.size() != 1) return null;
        String k = picked.iterator().next();
        for (Object o : items) if (o instanceof Data.Msg && ((Data.Msg) o).key().equals(k)) return (Data.Msg) o;
        return null;
    }

    private List<Data.Msg> pickedMsgs() {
        List<Data.Msg> out = new ArrayList<>();
        for (Object o : items) if (o instanceof Data.Msg && picked.contains(((Data.Msg) o).key())) out.add((Data.Msg) o);
        return out;
    }

    private void deletePicked() {
        List<Data.Msg> del = pickedMsgs();
        if (del.isEmpty()) return;
        int total = 0; for (Object o : items) if (o instanceof Data.Msg) total++;
        String head = del.size() == 1 ? "Delete this text?" : (del.size() == total ? "Delete all " + del.size() + " texts?" : "Delete " + del.size() + " texts?");
        Ui.confirm(this, t, head, "They're removed from this phone only. This can't be undone.", "Delete", () -> {
            for (Data.Msg m : del) hidden.add(m.key());
            endPick();
            show(lastMsgs);
            bg(() -> { for (Data.Msg m : del) Data.deleteMessage(this, m); });
        });
    }

    /** a swiped text disappears right away; it's really deleted a few seconds later unless UNDO is tapped */
    private void swipeDelete(Data.Msg m) {
        commitDelete();
        hidden.add(m.key());
        show(lastMsgs);
        undoBar.setText("Text deleted  ·  Undo");
        undoBar.setVisibility(View.VISIBLE);
        pendingDelete = () -> {
            pendingDelete = null;
            undoBar.setVisibility(View.GONE);
            Context app = getApplicationContext();
            Sender.WORK.execute(() -> Data.deleteMessage(app, m));
        };
        undoBar.setTag(m.key());
        main.postDelayed(pendingDelete, 4500);
    }

    private void undo() {
        if (pendingDelete == null) return;
        main.removeCallbacks(pendingDelete);
        pendingDelete = null;
        hidden.remove((String) undoBar.getTag());
        undoBar.setVisibility(View.GONE);
        show(lastMsgs);
    }

    private void commitDelete() {
        if (pendingDelete == null) return;
        main.removeCallbacks(pendingDelete);
        pendingDelete.run();
    }

    @Override void onDataChanged() {
        if (thread >= 0) { long th = thread; bg(() -> Data.markRead(this, th)); }
        load();
    }

    private void load() {
        if (thread < 0) return;
        long th = thread;
        bg(() -> {
            List<Data.Msg> msgs = Data.messages(this, th, 400);
            for (Data.Msg m : msgs) if (m.from != null) Data.name(this, m.from);
            ui(() -> show(msgs));
        });
    }

    private void show(List<Data.Msg> all) {
        lastMsgs = all;
        List<Data.Msg> msgs = new ArrayList<>();
        for (Data.Msg m : all) if (!hidden.contains(m.key())) msgs.add(m);
        // keep showing a just-sent text until the real one turns up (or two minutes pass)
        long now = System.currentTimeMillis();
        for (java.util.Iterator<Data.Msg> it = sending.iterator(); it.hasNext(); ) {
            Data.Msg p = it.next();
            boolean landed = false;
            for (Data.Msg m : all) {
                if (m.dir == Data.OUT && m.date >= p.date - 10000 && m.mms == p.mms
                        && TextUtils.equals(m.body == null ? null : m.body.trim(), p.body)) { landed = true; break; }
            }
            if (landed || now - p.date > 120000) it.remove();
            else msgs.add(p);
        }
        items.clear();
        long lastDay = -1, lastTime = 0;
        for (Data.Msg m : msgs) {
            long day = dayKey(m.date);
            if (day != lastDay) { items.add(new Day(dayLabel(m.date) + " · " + time(m.date))); lastDay = day; }
            else if (m.date - lastTime > 60 * 60 * 1000L) items.add(new Day(time(m.date)));
            lastTime = m.date;
            items.add(m);
        }
        adapter.notifyDataSetChanged();
        empty.setVisibility(msgs.isEmpty() ? View.VISIBLE : View.GONE);
        if (firstLoad) { firstLoad = false; list.setSelection(items.size() - 1); }
    }

    static long dayKey(long ms) { Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms); return c.get(Calendar.YEAR) * 1000L + c.get(Calendar.DAY_OF_YEAR); }

    private String time(long ms) { return android.text.format.DateFormat.getTimeFormat(this).format(ms); }

    private String dayLabel(long ms) {
        if (DateUtils.isToday(ms)) return "Today";
        if (DateUtils.isToday(ms + DateUtils.DAY_IN_MILLIS)) return "Yesterday";
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms);
        int flags = DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_ABBREV_WEEKDAY;
        if (c.get(Calendar.YEAR) == Calendar.getInstance().get(Calendar.YEAR)) flags |= DateUtils.FORMAT_NO_YEAR;
        return DateUtils.formatDateTime(this, ms, flags);
    }

    private String shortDay(long ms) {
        if (DateUtils.isToday(ms)) return "Today";
        if (DateUtils.isToday(ms + DateUtils.DAY_IN_MILLIS)) return "Yesterday";
        return DateUtils.formatDateTime(this, ms, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
    }

    // ---------- sending ----------

    private void send() {
        String text = input.getText().toString().trim();
        if (text.isEmpty() && picture == null) return;
        if (people.isEmpty()) { Toast.makeText(this, "No one to send to yet", Toast.LENGTH_SHORT).show(); return; }
        Data.Msg m = new Data.Msg();
        m.id = localId--; m.dir = Data.OUT; m.status = Data.ST_SENDING; m.date = System.currentTimeMillis();
        m.body = text.isEmpty() ? null : text;
        m.mms = people.size() > 1 || picture != null;
        if (picture != null) m.pictures.add(picture);
        sending.add(m);
        Sender.send(this, new ArrayList<>(people), text, picture);
        input.setText("");
        show(lastMsgs);
        setPicture(null);
        list.post(() -> list.setSelection(items.size() - 1));
    }

    private void pickPicture() {
        Intent pick = new Intent(MediaStore.ACTION_PICK_IMAGES);
        try { startActivityForResult(pick, 3); }
        catch (Exception e) { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 3); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 3 && res == RESULT_OK && data != null && data.getData() != null) setPicture(data.getData());
    }

    private void setPicture(Uri u) {
        picture = u;
        attachRow.setVisibility(u == null ? View.GONE : View.VISIBLE);
        if (u != null) loadInto(attachThumb, u, Ui.dp(this, 128));
    }

    // ---------- menu ----------

    private void menu() {
        List<String> items = new ArrayList<>(), icons = new ArrayList<>();
        boolean group = people.size() > 1;
        if (!group && !people.isEmpty()) { items.add("Call"); icons.add("phone"); }
        if (group) { items.add("People in this chat"); icons.add("group"); }
        else if (!people.isEmpty()) { items.add("Contact details"); icons.add("person"); }
        if (!group && !people.isEmpty()) { items.add("Block this number"); icons.add("block"); }
        items.add("Delete chat"); icons.add("trash");
        items.add("Colors and settings"); icons.add("palette");
        Ui.choose(this, t, nameView.getText().toString(), items.toArray(new String[0]), icons.toArray(new String[0]), which -> {
            switch (items.get(which)) {
                case "Call": dial(people.get(0)); break;
                case "People in this chat": showPeople(); break;
                case "Contact details": contact(people.get(0)); break;
                case "Block this number": block(this, t, people.get(0)); break;
                case "Delete chat":
                    Ui.confirm(this, t, "Delete this chat?", "Every text in this chat is removed from this phone. This can't be undone.", "Delete", () -> {
                        long th = thread;
                        bg(() -> { Data.deleteThread(this, th); Notify.cancel(this, th); ui(this::leave); });
                    });
                    break;
                default: startActivity(new Intent(this, SettingsActivity.class));
            }
        });
    }

    private void dial(String n) { startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null))); }

    private void contact(String n) {
        Intent i = new Intent(android.provider.ContactsContract.Intents.SHOW_OR_CREATE_CONTACT, Uri.fromParts("tel", n, null));
        try { startActivity(i); } catch (Exception e) { dial(n); }
    }

    private void showPeople() {
        String[] rows = new String[people.size()], icons = new String[people.size()];
        for (int i = 0; i < people.size(); i++) {
            String a = people.get(i), n = Data.name(this, a);
            rows[i] = n.equals(Data.pretty(a)) ? n : n + "  ·  " + Data.pretty(a);
            icons[i] = "person";
        }
        Ui.choose(this, t, "In this chat", rows, icons, which -> {
            String a = people.get(which);
            Ui.choose(this, t, Data.name(this, a), new String[]{"Call", "Text just them", "Contact details"},
                    new String[]{"phone", "pencil", "person"}, w -> {
                        if (w == 0) dial(a);
                        else if (w == 1) { ArrayList<String> one = new ArrayList<>(); one.add(a); startActivity(new Intent(this, ChatActivity.class).putStringArrayListExtra("to", one)); }
                        else contact(a);
                    });
        });
    }

    static void block(Context c, Theme t, String number) {
        Ui.confirm(c, t, "Block " + Data.name(c, number) + "?",
                "Texts and calls from " + Data.pretty(number) + " stop reaching you. You can unblock them in Settings, under Blocked numbers.", "Block", () -> {
                    try {
                        ContentValues v = new ContentValues();
                        v.put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number);
                        c.getContentResolver().insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, v);
                        Toast.makeText(c, "Blocked", Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        Toast.makeText(c, "Couldn't block. Make Comic your texting app first.", Toast.LENGTH_LONG).show();
                    }
                });
    }

    // ---------- pictures ----------

    void loadInto(ImageView v, Uri u, int width) {
        String key = u + "@" + width;
        v.setTag(key);
        Bitmap hit = PICS.get(key);
        if (hit != null) { v.setImageBitmap(hit); return; }
        v.setImageDrawable(null);
        bg(() -> {
            Bitmap bm = null;
            try {
                bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), u), (d, info, src) -> {
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    if (w > width) d.setTargetSize(width, Math.max(1, Math.round(h * (width / (float) w))));
                });
            } catch (Exception ignored) { }
            Bitmap f = bm;
            if (f != null) PICS.put(key, f);
            ui(() -> { if (key.equals(v.getTag()) && f != null) v.setImageBitmap(f); });
        });
    }

    // ---------- rows ----------

    private final class Adapter extends BaseAdapter {
        public int getCount() { return items.size(); }
        public Object getItem(int i) { return items.get(i); }
        public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 1; }

        public View getView(int i, View convert, ViewGroup parent) {
            Object o = items.get(i);
            Context c = ChatActivity.this;
            if (o instanceof Day) {
                FrameLayout f = new FrameLayout(c);
                f.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 14));
                f.addView(Ui.caption(c, ((Day) o).label, t), Ui.frame(-2, -2, Gravity.CENTER_HORIZONTAL));
                return f;
            }
            Data.Msg m = (Data.Msg) o;
            boolean mine = m.dir == Data.OUT;
            boolean on = picked.contains(m.key()), picking = !picked.isEmpty();
            LinearLayout wrap = new LinearLayout(c);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setGravity(mine ? Gravity.END : Gravity.START);
            wrap.setPadding(0, 0, 0, Ui.dp(c, 8));

            boolean group = people.size() > 1;
            Object prev = i > 0 ? items.get(i - 1) : null;
            boolean newSpeaker = !(prev instanceof Data.Msg) || ((Data.Msg) prev).dir != m.dir
                    || !TextUtils.equals(((Data.Msg) prev).from, m.from);
            if (group && !mine && newSpeaker && Prefs.names(c)) {
                TextView who = Ui.title(c, Data.name(c, m.from), 14, t.textOn(t.panel));
                who.setPadding(Ui.dp(c, 12), 0, 0, Ui.dp(c, 4));
                wrap.addView(who);
            }
            Object next = i + 1 < items.size() ? items.get(i + 1) : null;
            boolean lastOfRun = !(next instanceof Data.Msg) || ((Data.Msg) next).dir != m.dir || !TextUtils.equals(((Data.Msg) next).from, m.from);
            boolean tail = Prefs.tails(c) || lastOfRun;
            int fill = mine ? t.mine : t.theirs, fg = t.textOn(fill);
            LinearLayout bubble = new LinearLayout(c);
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setBackground(new Balloon(fill, t.ink, Ui.dp(c, 3), Ui.dp(c, 22),
                    tail ? (mine ? Balloon.RIGHT : Balloon.LEFT) : Balloon.NONE,
                    Ui.dp(c, 20), Ui.dp(c, 12), Ui.dp(c, 26), Ui.dp(c, 14), Ui.dp(c, 10)));
            if (!tail) wrap.setPadding(0, 0, 0, Ui.dp(c, 4));

            for (Uri p : m.pictures) {
                ImageView iv = new ImageView(c);
                iv.setAdjustViewBounds(true);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setMinimumHeight(Ui.dp(c, 120)); iv.setMinimumWidth(Ui.dp(c, 120));
                iv.setMaxWidth(Math.min(bubbleMax - Ui.dp(c, 28), Ui.dp(c, 260)));
                iv.setMaxHeight(Ui.dp(c, 340));
                Ui.clipRound(iv, Ui.dp(c, 14));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.bottomMargin = Ui.dp(c, 6); lp.topMargin = Ui.dp(c, 2);
                bubble.addView(iv, lp);
                loadInto(iv, p, Ui.dp(c, 260));
                iv.setOnClickListener(v -> { if (!picked.isEmpty()) togglePick(m); else startActivity(new Intent(c, PictureActivity.class).setData(p)); });
                iv.setOnLongClickListener(v -> { togglePick(m); return true; });
            }
            for (String[] f : m.files) {
                TextView fv = Ui.text(c, "▶  " + f[2] + " (tap to open)", Prefs.textSp(c) - 1, fg);
                fv.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 4));
                bubble.addView(fv);
                fv.setOnClickListener(v -> {
                    try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(f[0]), f[1]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
                    catch (Exception e) { Toast.makeText(c, "No app on this phone opens that", Toast.LENGTH_SHORT).show(); }
                });
            }
            String body = m.body;
            if (m.notDownloaded) body = m.status == Data.ST_WAITING ? "Getting the picture message..." : "Picture message. Tap to download it.";
            if (!TextUtils.isEmpty(body)) {
                TextView tv = Ui.text(c, body, Prefs.textSp(c), fg);
                tv.setLineSpacing(0, 1.22f);
                tv.setMaxWidth(bubbleMax - Ui.dp(c, 28));
                if (!m.notDownloaded) {
                    tv.setAutoLinkMask(Linkify.WEB_URLS | Linkify.PHONE_NUMBERS | Linkify.EMAIL_ADDRESSES);
                    tv.setLinkTextColor(fg);
                    tv.setText(body);
                }
                bubble.addView(tv);
                tv.setOnLongClickListener(v -> { togglePick(m); return true; });
                tv.setOnClickListener(v -> { if (!picked.isEmpty()) togglePick(m); else tapped(m); });
                if (picking) { tv.setAutoLinkMask(0); tv.setText(body); tv.setMovementMethod(null); }
            }
            bubble.setOnClickListener(v -> { if (!picked.isEmpty()) togglePick(m); else tapped(m); });
            bubble.setOnLongClickListener(v -> { togglePick(m); return true; });
            if (on) {
                ImageView ck = new ImageView(c);
                ck.setImageDrawable(new Icon("check", t.textOn(t.accent), Ui.dp(c, 3)));
                ck.setPadding(Ui.dp(c, 5), Ui.dp(c, 5), Ui.dp(c, 5), Ui.dp(c, 5));
                ck.setBackground(Ui.box(t.accent, Ui.dp(c, 15), t.ink, Ui.dp(c, 2.5f)));
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(c, 30), Ui.dp(c, 30));
                cl.bottomMargin = Ui.dp(c, 4);
                wrap.addView(ck, cl);
            }
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
            wrap.addView(bubble, blp);

            String status = null;
            if (m.status == Data.ST_FAILED) status = "Didn't send · Tap to try again";
            else if (m.status == Data.ST_SENDING) status = "Sending...";
            else if (mine && isLastMine(i)) status = m.status == Data.ST_DELIVERED ? "Delivered" : "Sent";
            if (expanded.contains(m.key())) status = (status == null ? "" : status + " · ") + time(m.date);
            if (status != null) {
                TextView st = Ui.title(c, status, 13, m.status == Data.ST_FAILED ? t.textOn(t.accent) : t.textOn(t.panel));
                if (m.status == Data.ST_FAILED) {
                    st.setBackground(Ui.box(t.accent, Ui.dp(c, 4), t.ink, Ui.dp(c, 2)));
                    st.setPadding(Ui.dp(c, 8), Ui.dp(c, 3), Ui.dp(c, 8), Ui.dp(c, 2));
                    st.setOnClickListener(v -> Sender.WORK.execute(() -> Sender.retry(getApplicationContext(), m, thread)));
                } else st.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), 0);
                LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2); sl.topMargin = Ui.dp(c, 2);
                wrap.addView(st, sl);
            }
            if (on) {
                wrap.setBackground(Ui.box(Ui.withAlpha(t.accent, 0x59), Ui.dp(c, 14), 0, 0));
                wrap.setPadding(Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 10));
            }
            wrap.setOnClickListener(v -> { if (!picked.isEmpty()) togglePick(m); });
            SwipeRow row = new SwipeRow(c, t, wrap, Ui.dp(c, 2));
            row.enabled = !picking;
            row.onSwiped = () -> swipeDelete(m);
            return row;
        }

        private boolean isLastMine(int i) {
            for (int k = items.size() - 1; k >= 0; k--) {
                Object o = items.get(k);
                if (o instanceof Data.Msg && ((Data.Msg) o).dir == Data.OUT) return k == i;
            }
            return false;
        }
    }

    private void tapped(Data.Msg m) {
        if (m.notDownloaded && m.status != Data.ST_WAITING) { Mms.downloadAgain(getApplicationContext(), m.id); m.status = Data.ST_WAITING; adapter.notifyDataSetChanged(); return; }
        if (!expanded.remove(m.key())) expanded.add(m.key());
        adapter.notifyDataSetChanged();
    }

    private void options(Data.Msg m) {
        List<String> items = new ArrayList<>(), icons = new ArrayList<>();
        if (!TextUtils.isEmpty(m.body)) { items.add("Copy text"); icons.add("copy"); }
        items.add("Share"); icons.add("share");
        if (m.status == Data.ST_FAILED) { items.add("Try sending again"); icons.add("retry"); }
        items.add("Details"); icons.add("info");
        items.add("Delete"); icons.add("trash");
        Ui.choose(this, t, null, items.toArray(new String[0]), icons.toArray(new String[0]), which -> {
            switch (items.get(which)) {
                case "Copy text":
                    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("text", m.body));
                    break;
                case "Share": {
                    Intent s = new Intent(Intent.ACTION_SEND);
                    if (!m.pictures.isEmpty()) { s.setType("image/*"); s.putExtra(Intent.EXTRA_STREAM, m.pictures.get(0)); s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                    else s.setType("text/plain");
                    if (m.body != null) s.putExtra(Intent.EXTRA_TEXT, m.body);
                    startActivity(Intent.createChooser(s, "Share"));
                    break;
                }
                case "Try sending again": Sender.WORK.execute(() -> Sender.retry(getApplicationContext(), m, thread)); break;
                case "Details": {
                    String who = m.dir == Data.OUT ? "From: You" : "From: " + Data.name(this, m.from) + (m.from != null ? " (" + Data.pretty(m.from) + ")" : "");
                    String kind = m.mms ? "Picture or group message (MMS)" : "Text (SMS)";
                    String when = DateUtils.formatDateTime(this, m.date, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_SHOW_YEAR);
                    String st = m.status == Data.ST_FAILED ? "\nDidn't send" : m.status == Data.ST_DELIVERED ? "\nDelivered" : m.status == Data.ST_SENDING ? "\nSending" : "";
                    TextView body = Ui.text(this, who + "\n" + when + "\n" + kind + st, 16, t.textOn(t.theirs));
                    Ui.sheet(this, t, "Details", body).show();
                    break;
                }
                default:
                    Ui.confirm(this, t, "Delete this text?", "It's removed from this phone only.", "Delete", () -> bg(() -> Data.deleteMessage(this, m)));
            }
        });
    }
}
