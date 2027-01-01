package io.github.jwillhub.messages;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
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
    private FrameLayout headFace;
    private ImageView pickCopy, pickMore;
    private Runnable pendingDelete;
    /** texts just sent, shown right away until the phone's message store has them */
    private final List<Data.Msg> sending = new ArrayList<>();
    /** reactions shown on each balloon: message key -> (who -> emoji) */
    private final java.util.Map<String, java.util.LinkedHashMap<String, String>> reactions = new java.util.HashMap<>();
    private Data.Msg replyTo;
    /** reaction texts folded into a balloon, so they go when it goes */
    private final java.util.Map<String, List<Data.Msg>> reactionMsgs = new java.util.HashMap<>();
    private LinearLayout replyRow, reactRow;
    private TextView replyText;
    private static long localId = -1;
    private int bubbleMax;
    private final Adapter adapter = new Adapter();
    private static final LruCache<String, Bitmap> PICS = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    private static final class Day { final String label; Day(String l) { label = l; } }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        lastState = b;
        bubbleMax = Math.round((getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 70)) * 0.8f);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        Ui.fullScreen(col, t);

        // header: back, their circle and name, call, more
        LinearLayout bar = Ui.bar(this, t);
        int acc = t.accentOnInk();
        ImageView back = Ui.barIcon(this, "back", acc, "Back");
        bar.addView(back);
        back.setOnClickListener(v -> leave());
        headFace = new FrameLayout(this);
        bar.addView(headFace, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        nameView = Ui.text(this, "", 18, acc);
        nameView.setTypeface(Ui.medium(this));
        nameView.setSingleLine(true); nameView.setEllipsize(TextUtils.TruncateAt.END);
        nameView.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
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
        box.addView(bar);
        normalBar = bar;

        // the strip that replaces it while texts are picked
        pickBar = Ui.bar(this, t);
        ImageView done = Ui.barIcon(this, "close", acc, "Stop picking");
        pickBar.addView(done);
        done.setOnClickListener(v -> endPick());
        pickCount = Ui.title(this, "", 22, acc);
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
        box.addView(pickBar);

        // the rounded card the chat sits in
        FrameLayout panel = new FrameLayout(this);
        panel.setBackground(new Wallpaper(this, t));
        Ui.clipRound(panel, Ui.dp(this, 30));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, 0, 1f);
        pl.leftMargin = Ui.dp(this, 6); pl.rightMargin = Ui.dp(this, 6); pl.topMargin = Ui.dp(this, 4);
        box.addView(panel, pl);
        list = new ListView(this);
        list.setStackFromBottom(true);
        list.setTranscriptMode(AbsListView.TRANSCRIPT_MODE_NORMAL);
        list.setDivider(new ColorDrawable(0)); list.setDividerHeight(0);
        list.setSelector(new ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        list.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 10));
        list.setAdapter(adapter);
        panel.addView(list, new FrameLayout.LayoutParams(-1, -1));
        empty = Ui.caption(this, "", t);
        panel.addView(empty, Ui.frame(-2, -2, Gravity.CENTER));
        empty.setVisibility(View.GONE);
        undoBar = Ui.text(this, "", 15, t.textOn(t.accent));
        undoBar.setTypeface(Ui.medium(this));
        undoBar.setGravity(Gravity.CENTER);
        undoBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), Ui.dp(this, 12));
        undoBar.setBackground(Ui.press(Ui.box(t.accent, Ui.dp(this, 22), t.ink, Ui.dp(this, 3)), t.ink));
        undoBar.setElevation(Ui.dp(this, 4));
        FrameLayout.LayoutParams ul = Ui.frame(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); ul.bottomMargin = Ui.dp(this, 14);
        panel.addView(undoBar, ul);
        undoBar.setVisibility(View.GONE);
        undoBar.setOnClickListener(v -> undo());

        // the emoji strip that shows when one text is picked
        reactRow = new LinearLayout(this);
        reactRow.setGravity(Gravity.CENTER);
        reactRow.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        reactRow.setBackground(Ui.box(t.theirs, Ui.dp(this, 26), t.ink, Ui.dp(this, 3)));
        reactRow.setElevation(Ui.dp(this, 6));
        for (String e : Extras.EMOJI) {
            TextView em = new TextView(this);
            em.setText(e); em.setTextSize(24); em.setGravity(Gravity.CENTER);
            em.setBackground(Ui.press(new ColorDrawable(0), t.ink));
            em.setContentDescription("React " + e);
            reactRow.addView(em, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 46)));
            em.setOnClickListener(v -> react(e));
        }
        FrameLayout.LayoutParams rxl = Ui.frame(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL); rxl.topMargin = Ui.dp(this, 10);
        panel.addView(reactRow, rxl);
        reactRow.setVisibility(View.GONE);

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

        // "Replying to" strip after a swipe right
        replyRow = new LinearLayout(this);
        replyRow.setGravity(Gravity.CENTER_VERTICAL);
        replyRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
        replyRow.setBackground(Ui.panel(this, t.theirs, t.ink));
        ImageView ri = new ImageView(this);
        ri.setImageDrawable(new Icon("reply", t.textOn(t.theirs), Ui.dp(this, 2.4f)));
        replyRow.addView(ri, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        replyText = Ui.text(this, "", 14, t.textOn(t.theirs));
        replyText.setMaxLines(2); replyText.setEllipsize(TextUtils.TruncateAt.END);
        replyText.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 6), 0);
        replyRow.addView(replyText, Ui.weight());
        ImageView rx = Ui.iconButton(this, "close", t.theirs, t.ink, t.textOn(t.theirs), 38, "Stop replying");
        replyRow.addView(rx);
        rx.setOnClickListener(v -> setReply(null));
        replyRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams rrl = new LinearLayout.LayoutParams(-1, -2); rrl.topMargin = Ui.dp(this, 10);
        col.addView(replyRow, rrl);

        // your saved quick replies
        java.util.List<String> quick = Extras.quick(this);
        if (Extras.showQuick(this) && !quick.isEmpty()) {
            android.widget.HorizontalScrollView qs = new android.widget.HorizontalScrollView(this);
            qs.setHorizontalScrollBarEnabled(false);
            LinearLayout qr = new LinearLayout(this);
            qs.addView(qr);
            for (String q : quick) {
                TextView chip = Ui.text(this, q, 14, t.textOn(t.theirs));
                chip.setTypeface(Ui.comicRegular(this));
                chip.setSingleLine(true);
                chip.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 9));
                chip.setBackground(Ui.press(Ui.box(Ui.soft(t), Ui.dp(this, 19), 0, 0), t.ink));
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2); cl.rightMargin = Ui.dp(this, 8);
                qr.addView(chip, cl);
                chip.setOnClickListener(v -> {
                    String cur = input.getText().toString();
                    input.setText(cur.trim().isEmpty() ? q : cur.replaceAll("\\s+$", "") + " " + q);
                    input.setSelection(input.length());
                    input.requestFocus();
                });
            }
            LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(-1, -2); ql.topMargin = Ui.dp(this, 10);
            col.addView(qs, ql);
        }

        // typing row: a round + for Camera and Photos, one long bar, then send
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2); rlp.topMargin = Ui.dp(this, 12);
        col.addView(row, rlp);
        int fg = t.textOn(t.theirs);
        ImageView plus = Ui.iconButton(this, "plus", Ui.soft(t), 0, fg, 48, "Add a photo or picture");
        LinearLayout.LayoutParams pll = new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)); pll.rightMargin = Ui.dp(this, 8); pll.bottomMargin = Ui.dp(this, 1);
        row.addView(plus, pll);
        LinearLayout typeBar = new LinearLayout(this);
        typeBar.setGravity(Gravity.BOTTOM);
        typeBar.setBackground(Ui.box(Ui.soft(t), Ui.dp(this, 25), 0, 0));
        typeBar.setPadding(Ui.dp(this, 6), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        typeBar.setMinimumHeight(Ui.dp(this, 50));
        plus.setOnClickListener(v -> Ui.choose(this, t, "Add to this text", new String[]{"Camera", "Photos"},
                new String[]{"camera", "photo"}, which -> { if (which == 0) takePhoto(); else pickPicture(); }));
        input = new EditText(this);
        input.setHint("Text message");
        input.setTypeface(Ui.comic(this)); input.setTextSize(Prefs.textSp(this) - 1);
        input.setTextColor(fg); input.setHintTextColor(Ui.withAlpha(fg, 0x8C));
        input.setBackground(null);
        input.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
        input.setMinHeight(Ui.dp(this, 44)); input.setMaxLines(6);
        Ui.selection(input, t, t.theirs);
        input.setInputType(EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_FLAG_CAP_SENTENCES | EditorInfo.TYPE_TEXT_FLAG_AUTO_CORRECT
                | (Prefs.enterSends(this) ? 0 : EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE));
        if (Prefs.enterSends(this)) {
            input.setImeOptions(EditorInfo.IME_ACTION_SEND);
            input.setOnEditorActionListener((v, a, e) -> { if (a == EditorInfo.IME_ACTION_SEND || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) { send(); return true; } return false; });
        }
        typeBar.addView(input, Ui.weight());
        LinearLayout.LayoutParams blp = Ui.weight(); blp.rightMargin = Ui.dp(this, 8);
        row.addView(typeBar, blp);
        ImageView sendBtn = Ui.iconButton(this, "send", t.accent, 0, t.textOn(t.accent), 50, "Send");
        sendBtn.setImageDrawable(new Icon("send", t.textOn(t.accent), Ui.dp(this, 2.2f)));
        row.addView(sendBtn);
        sendBtn.setOnClickListener(v -> send());
        setContentView(col);
        open(getIntent());
    }

    @Override protected void onNewIntent(Intent in) {
        super.onNewIntent(in); setIntent(in); firstLoad = true;
        saveDraft(); input.setText(""); setPicture(null);
        open(in);
    }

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
        String sharedPic = in.getStringExtra("share_pic");
        if (sharedPic != null) setPicture(Uri.parse(sharedPic));
        final List<String> want = to;
        bg(() -> {
            long th = thread;
            List<String> who = want;
            if (th < 0 && !who.isEmpty()) th = Data.threadFor(this, who);
            if (th >= 0 && who.isEmpty()) who = Data.threadAddresses(this, th);
            long fth = th; List<String> fwho = who;
            String title = Data.title(this, who);
            ui(() -> {
                thread = fth; people = fwho; nameView.setText(title); call.setVisibility(fwho.size() == 1 ? View.VISIBLE : View.GONE);
                headFace.removeAllViews();
                if (!fwho.isEmpty()) headFace.addView(Ui.avatar(this, fwho.size() > 1 ? title : Data.name(this, fwho.get(0)), 40, t, Ui.personColor(t, fwho.get(0))), new FrameLayout.LayoutParams(-1, -1));
                // bring back words typed here earlier and not sent
                String d = Extras.draft(this, fwho);
                if (d != null && input.length() == 0) { input.setText(d); input.setSelection(input.length()); }
                onResumeThread(); load();
            });
        });
    }

    @Override protected void onResume() { super.onResume(); onResumeThread(); }

    private void onResumeThread() {
        if (thread < 0) return;
        Notify.showing = thread;
        long th = thread;
        bg(() -> { Data.markRead(this, th); Notify.cancel(this, th); });
    }

    @Override protected void onPause() { super.onPause(); Notify.showing = -1; commitDelete(); saveDraft(); }

    /** keeps unsent words for this chat, so they're still there next time it's opened */
    private void saveDraft() {
        if (people == null || people.isEmpty() || input == null) return;
        Extras.setDraft(this, people, input.getText().toString());
    }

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
        reactRow.setVisibility(one != null && one.id > 0 ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    private void endPick() { picked.clear(); refreshPick(); }

    private List<Data.Msg> withReactions(List<Data.Msg> msgs) {
        List<Data.Msg> out = new ArrayList<>(msgs);
        for (Data.Msg m : msgs) { List<Data.Msg> r = reactionMsgs.get(m.key()); if (r != null) out.addAll(r); }
        return out;
    }

    // ---------- reactions, replies ----------

    private void react(String emoji) {
        Data.Msg m = onlyPicked();
        endPick();
        if (m == null) return;
        LinkedHashMapHolder.of(reactions, m.key());
        boolean same = emoji.equals(reactions.get(m.key()).get("me"));
        Extras.setMyReaction(this, m.key(), same ? null : emoji);
        if (!same && Extras.sendReactions(this) && !people.isEmpty())
            Sender.send(this, new ArrayList<>(people), Extras.reactionText(emoji, quoteOf(m)), null);
        show(lastMsgs);
    }

    /** the words a reply or reaction quotes: a reply's own words, or "Picture" */
    private static String quoteOf(Data.Msg m) {
        String b = m.body;
        String[] r = Extras.parseReply(b);
        if (r != null) b = r[1];
        if (TextUtils.isEmpty(b)) b = m.pictures.isEmpty() ? "" : "Picture";
        return b;
    }

    private void setReply(Data.Msg m) {
        replyTo = m;
        replyRow.setVisibility(m == null ? View.GONE : View.VISIBLE);
        if (m != null) {
            String who = m.dir == Data.OUT ? "yourself" : Data.name(this, m.from);
            replyText.setText("Replying to " + who + ": " + quoteOf(m));
            input.requestFocus();
            getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(input, 0);
        }
    }

    private static final class LinkedHashMapHolder {
        static void of(java.util.Map<String, java.util.LinkedHashMap<String, String>> map, String key) {
            if (!map.containsKey(key)) map.put(key, new java.util.LinkedHashMap<>());
        }
    }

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
        Ui.confirm(this, t, head, "They go to your Deleted folder, where you can put them back for " + Trash.DAYS + " days.", "Delete", () -> {
            List<Data.Msg> all = withReactions(del);
            for (Data.Msg m : all) hidden.add(m.key());
            for (Data.Msg m : del) Extras.setMyReaction(this, m.key(), null);
            endPick();
            show(lastMsgs);
            String who = nameView.getText().toString();
            bg(() -> Trash.addTexts(this, thread, who, all));
        });
    }

    /** a swiped text disappears right away; it's really deleted a few seconds later unless UNDO is tapped */
    private void swipeDelete(Data.Msg m) {
        commitDelete();
        List<Data.Msg> all = withReactions(java.util.Collections.singletonList(m));
        for (Data.Msg x : all) hidden.add(x.key());
        show(lastMsgs);
        undoBar.setText("Text deleted  ·  Undo");
        undoBar.setVisibility(View.VISIBLE);
        pendingDelete = () -> {
            pendingDelete = null;
            undoBar.setVisibility(View.GONE);
            Context app = getApplicationContext();
            Extras.setMyReaction(app, m.key(), null);
            String who = nameView.getText().toString(); long th = thread;
            Sender.WORK.execute(() -> Trash.addTexts(app, th, who, all));
        };
        undoBar.setTag(all);
        main.postDelayed(pendingDelete, 4500);
    }

    private void undo() {
        if (pendingDelete == null) return;
        main.removeCallbacks(pendingDelete);
        pendingDelete = null;
        for (Object x : (List<?>) undoBar.getTag()) hidden.remove(((Data.Msg) x).key());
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
        reactions.clear(); reactionMsgs.clear();
        for (Data.Msg m : all) {
            if (hidden.contains(m.key())) continue;
            String[] rx = m.mms && !m.pictures.isEmpty() ? null : Extras.parseReaction(m.body);
            Data.Msg target = null;
            if (rx != null) for (int k = msgs.size() - 1; k >= 0 && k >= msgs.size() - 200; k--) {
                if (Extras.quotes(rx[1], quoteOf(msgs.get(k)))) { target = msgs.get(k); break; }
            }
            if (target != null) {
                String who = m.dir == Data.OUT ? "me" : (m.from == null ? "them" : m.from);
                LinkedHashMapHolder.of(reactions, target.key());
                if (rx[0] == null) reactions.get(target.key()).remove(who); else reactions.get(target.key()).put(who, rx[0]);
                reactionMsgs.computeIfAbsent(target.key(), k -> new ArrayList<>()).add(m);
                continue; // the reaction shows on the balloon, not as its own text
            }
            msgs.add(m);
        }
        for (Data.Msg m : msgs) {
            String mine = Extras.myReaction(this, m.key());
            if (mine != null) { LinkedHashMapHolder.of(reactions, m.key()); reactions.get(m.key()).put("me", mine); }
        }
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
        if (replyTo != null && !text.isEmpty()) text = Extras.replyText(quoteOf(replyTo), text);
        setReply(null);
        Data.Msg m = new Data.Msg();
        m.id = localId--; m.dir = Data.OUT; m.status = Data.ST_SENDING; m.date = System.currentTimeMillis();
        m.body = text.isEmpty() ? null : text;
        m.mms = people.size() > 1 || picture != null;
        if (picture != null) m.pictures.add(picture);
        sending.add(m);
        Sender.send(this, new ArrayList<>(people), text, picture);
        input.setText("");
        if (people != null) Extras.setDraft(this, people, null);
        show(lastMsgs);
        setPicture(null);
        list.post(() -> list.setSelection(items.size() - 1));
    }

    private void pickPicture() {
        Intent pick = new Intent(MediaStore.ACTION_PICK_IMAGES);
        try { startActivityForResult(pick, 3); }
        catch (Exception e) { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 3); }
    }

    private java.io.File photoFile;
    private Bundle lastState;

    /** opens the phone's camera; the photo it takes is attached to the text like a picked one */
    private void takePhoto() {
        photoFile = PduFiles.file(this, "cam_" + System.currentTimeMillis() + ".jpg");
        Uri out = PduFiles.uri(photoFile);
        Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, out)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        cam.setClipData(android.content.ClipData.newRawUri("photo", out));
        try { startActivityForResult(cam, 4); }
        catch (Exception e) { Toast.makeText(this, "No camera app found on this phone", Toast.LENGTH_LONG).show(); }
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        if (photoFile != null) b.putString("photo_file", photoFile.getPath());
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 3 && res == RESULT_OK && data != null && data.getData() != null) setPicture(data.getData());
        if (req == 4) {
            if (photoFile == null && lastState != null && lastState.getString("photo_file") != null) photoFile = new java.io.File(lastState.getString("photo_file"));
            if (res == RESULT_OK && photoFile != null && photoFile.length() > 0) setPicture(Uri.fromFile(photoFile));
            else if (photoFile != null) photoFile.delete();
        }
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
        boolean isMuted = Extras.muted(this, thread);
        items.add(isMuted ? "Turn notifications back on" : "Mute notifications"); icons.add(isMuted ? "bell" : "belloff");
        boolean arch = Extras.isArchived(this, thread);
        items.add(arch ? "Move out of archive" : "Archive chat"); icons.add(arch ? "unarchive" : "archive");
        items.add("Delete chat"); icons.add("trash");
        items.add("Colors and settings"); icons.add("palette");
        Ui.choose(this, t, nameView.getText().toString(), items.toArray(new String[0]), icons.toArray(new String[0]), which -> {
            switch (items.get(which)) {
                case "Call": dial(people.get(0)); break;
                case "People in this chat": showPeople(); break;
                case "Contact details": contact(people.get(0)); break;
                case "Block this number": block(this, t, people.get(0)); break;
                case "Mute notifications": MainActivity.askMute(this, t, thread); break;
                case "Turn notifications back on": Extras.mute(this, thread, 0); Toast.makeText(this, "Notifications are back on", Toast.LENGTH_SHORT).show(); break;
                case "Archive chat": Extras.archive(this, thread, true); Toast.makeText(this, "Archived", Toast.LENGTH_SHORT).show(); leave(); break;
                case "Move out of archive": Extras.archive(this, thread, false); Toast.makeText(this, "Moved back to your chats", Toast.LENGTH_SHORT).show(); break;
                case "Delete chat":
                    Ui.confirm(this, t, "Delete this chat?", "It goes to your Deleted folder, where you can put it back for " + Trash.DAYS + " days.", "Delete", () -> {
                        long th = thread;
                        bg(() -> { Trash.addChat(this, th); Notify.cancel(this, th); ui(this::leave); });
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
                        Toast.makeText(c, "Couldn't block. Make Messages your texting app first.", Toast.LENGTH_LONG).show();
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
                TextView who = Ui.text(c, Data.name(c, m.from), 12, Ui.withAlpha(t.onPanel(), 0xB3));
                who.setPadding(Ui.dp(c, 12), 0, 0, Ui.dp(c, 4));
                wrap.addView(who);
            }
            Object next = i + 1 < items.size() ? items.get(i + 1) : null;
            boolean lastOfRun = !(next instanceof Data.Msg) || ((Data.Msg) next).dir != m.dir || !TextUtils.equals(((Data.Msg) next).from, m.from);
            boolean tail = Prefs.tails(c) || lastOfRun;
            int fill = mine ? t.mine : t.theirs, fg = t.textOn(fill);
            LinearLayout bubble = new LinearLayout(c);
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setBackground(new Balloon(fill, t.ink, on ? Ui.dp(c, 2.5f) : 0, Ui.dp(c, 20),
                    tail ? (mine ? Balloon.RIGHT : Balloon.LEFT) : Balloon.NONE,
                    0, 0, 0, Ui.dp(c, 15), Ui.dp(c, 10)));
            if (!tail) wrap.setPadding(0, 0, 0, Ui.dp(c, 3));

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
                TextView fv = Ui.text(c, "▶  " + f[2], Prefs.textSp(c) - 1, fg);
                fv.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 4));
                bubble.addView(fv);
                fv.setOnClickListener(v -> {
                    try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(f[0]), f[1]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
                    catch (Exception e) { Toast.makeText(c, "No app on this phone opens that", Toast.LENGTH_SHORT).show(); }
                });
            }
            String body = m.body;
            if (m.notDownloaded) body = m.status == Data.ST_WAITING ? "Getting the picture message..." : "Picture message";
            String[] reply = m.notDownloaded ? null : Extras.parseReply(body);
            if (reply != null) {
                TextView qv = Ui.text(c, reply[0], Prefs.textSp(c) - 3, Ui.withAlpha(fg, 0xC0));
                qv.setTypeface(Ui.comicRegular(c), android.graphics.Typeface.ITALIC);
                qv.setMaxLines(2); qv.setEllipsize(TextUtils.TruncateAt.END);
                qv.setMaxWidth(bubbleMax - Ui.dp(c, 40));
                qv.setPadding(Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4));
                android.graphics.drawable.LayerDrawable bar = new android.graphics.drawable.LayerDrawable(new Drawable[]{
                        Ui.box(Ui.withAlpha(t.ink, 0x14), Ui.dp(c, 6), 0, 0), Ui.box(t.ink, Ui.dp(c, 2), 0, 0)});
                bar.setLayerWidth(1, Ui.dp(c, 3));
                qv.setBackground(bar);
                LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(-2, -2); ql.bottomMargin = Ui.dp(c, 6);
                bubble.addView(qv, ql);
                body = reply[1];
            }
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
                ck.setImageDrawable(new Icon("check", t.textOn(t.accent), Ui.dp(c, 2.4f)));
                ck.setPadding(Ui.dp(c, 5), Ui.dp(c, 5), Ui.dp(c, 5), Ui.dp(c, 5));
                ck.setBackground(Ui.box(t.accent, Ui.dp(c, 13), 0, 0));
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(c, 26), Ui.dp(c, 26));
                cl.bottomMargin = Ui.dp(c, 4);
                wrap.addView(ck, cl);
            }
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
            wrap.addView(bubble, blp);

            java.util.LinkedHashMap<String, String> rx = reactions.get(m.key());
            if (rx != null && !rx.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                java.util.Map<String, Integer> count = new java.util.LinkedHashMap<>();
                for (String e : rx.values()) count.merge(e, 1, Integer::sum);
                for (java.util.Map.Entry<String, Integer> en : count.entrySet()) { sb.append(en.getKey()); if (en.getValue() > 1) sb.append(en.getValue()); sb.append(' '); }
                TextView badge = Ui.text(c, sb.toString().trim(), 14, t.textOn(t.theirs));
                badge.setPadding(Ui.dp(c, 8), Ui.dp(c, 3), Ui.dp(c, 8), Ui.dp(c, 3));
                badge.setBackground(Ui.ring(t.theirs, Ui.dp(c, 14), Ui.mix(t.bg, t.panel, 0.77f), Ui.dp(c, 2)));
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
                bl.topMargin = -Ui.dp(c, 12);
                if (mine) bl.rightMargin = Ui.dp(c, 54); else bl.leftMargin = Ui.dp(c, 54);
                wrap.addView(badge, bl);
                badge.setContentDescription("Reactions " + sb);
            }

            String code = mine ? null : Extras.code(m.body);
            if (code != null) {
                LinearLayout cp = new LinearLayout(c);
                cp.setGravity(Gravity.CENTER_VERTICAL);
                cp.setPadding(Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 14), Ui.dp(c, 6));
                cp.setBackground(Ui.press(Ui.box(t.accent, Ui.dp(c, 18), 0, 0), t.ink));
                ImageView ki = new ImageView(c);
                ki.setImageDrawable(new Icon("copy", t.textOn(t.accent), Ui.dp(c, 2f)));
                cp.addView(ki, new LinearLayout.LayoutParams(Ui.dp(c, 18), Ui.dp(c, 18)));
                TextView ct = Ui.text(c, "Copy code " + code, 14, t.textOn(t.accent));
                ct.setTypeface(Ui.medium(c));
                ct.setPadding(Ui.dp(c, 8), 0, 0, 0);
                cp.addView(ct);
                cp.setContentDescription("Copy code " + code);
                cp.setOnClickListener(v -> { Extras.copyCode(c, code); Toast.makeText(c, "Code copied", Toast.LENGTH_SHORT).show(); });
                LinearLayout.LayoutParams cpl = new LinearLayout.LayoutParams(-2, -2); cpl.topMargin = Ui.dp(c, 4); cpl.leftMargin = Ui.dp(c, 4);
                wrap.addView(cp, cpl);
            }

            String status = null;
            if (m.status == Data.ST_FAILED) status = "Didn't send · Try again";
            else if (m.status == Data.ST_SENDING) status = "Sending...";
            else if (mine && isLastMine(i)) status = m.status == Data.ST_DELIVERED ? "Delivered" : "Sent";
            if (expanded.contains(m.key())) status = (status == null ? "" : status + " · ") + time(m.date);
            if (status != null) {
                TextView st = Ui.text(c, status, 11, m.status == Data.ST_FAILED ? t.textOn(t.accent) : Ui.withAlpha(t.onPanel(), 0x99));
                st.setTypeface(Ui.comicRegular(c));
                if (m.status == Data.ST_FAILED) {
                    st.setTypeface(Ui.medium(c));
                    st.setBackground(Ui.box(t.accent, Ui.dp(c, 10), 0, 0));
                    st.setPadding(Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4));
                    st.setOnClickListener(v -> Sender.WORK.execute(() -> Sender.retry(getApplicationContext(), m, thread)));
                } else st.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), 0);
                LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2); sl.topMargin = Ui.dp(c, 2);
                wrap.addView(st, sl);
            }
            if (on) {
                // a picked text pops: a thin outline and a touch bigger, nothing shaded behind it
                wrap.setClipChildren(false); wrap.setClipToPadding(false);
                wrap.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 12));
                final View bb = bubble;
                bb.post(() -> { bb.setPivotX(mine ? bb.getWidth() : 0); bb.setPivotY(bb.getHeight() / 2f); });
                bb.setScaleX(1.05f); bb.setScaleY(1.05f);
            }
            wrap.setOnClickListener(v -> { if (!picked.isEmpty()) togglePick(m); });
            SwipeRow row = new SwipeRow(c, t, wrap, Ui.dp(c, 2), true);
            row.enabled = !picking && m.id > 0;
            row.onSwiped = () -> swipeDelete(m);
            row.onReply = () -> setReply(m);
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
                    Ui.confirm(this, t, "Delete this text?", "It goes to your Deleted folder for " + Trash.DAYS + " days.", "Delete", () -> {
                        String who = nameView.getText().toString();
                        bg(() -> Trash.addTexts(this, thread, who, withReactions(java.util.Collections.singletonList(m))));
                    });
            }
        });
    }
}
