package io.github.jwillhub.messages;

import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** "Share" from another app lands here: pick a chat (or start one) and the words or picture wait in the typing box. */
public final class ShareActivity extends Base {
    private final List<Data.Convo> convos = new ArrayList<>();
    private String text;
    private Uri picture;
    private final Adapter adapter = new Adapter();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent in = getIntent();
        String subject = in.getStringExtra(Intent.EXTRA_SUBJECT);
        CharSequence body = in.getCharSequenceExtra(Intent.EXTRA_TEXT);
        text = body == null ? null : body.toString();
        if (subject != null && text != null && !text.contains(subject)) text = subject + "\n" + text;
        Uri stream = in.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
        String type = in.getType();

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(t.bg);
        Ui.fitInsets(col, 16);
        LinearLayout box = Ui.joinedBox(this, t);
        col.addView(box, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout bar = Ui.bar(this, t);
        bar.setBackgroundColor(t.ink);
        ImageView back = Ui.barIcon(this, "close", t.accentOnInk(), "Cancel");
        bar.addView(back);
        back.setOnClickListener(v -> finish());
        TextView title = Ui.title(this, "Send to...", 30, t.accentOnInk());
        title.setPadding(Ui.dp(this, 4), Ui.dp(this, 3), 0, 0);
        bar.addView(title, Ui.weight());
        box.addView(bar);

        TextView what = Ui.text(this, "", 14, t.onPanel());
        what.setMaxLines(2); what.setEllipsize(TextUtils.TruncateAt.END);
        what.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), 0);
        box.addView(what);

        FrameLayout panel = new FrameLayout(this);
        panel.setPadding(Ui.dp(this, 3), 0, Ui.dp(this, 3), Ui.dp(this, 3));
        box.addView(panel, new LinearLayout.LayoutParams(-1, 0, 1f));
        ListView list = new ListView(this);
        list.setDivider(new ColorDrawable(0)); list.setDividerHeight(Ui.dp(this, 8));
        list.setSelector(new ColorDrawable(0)); list.setClipToPadding(false);
        list.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        list.setAdapter(adapter);
        panel.addView(list, new FrameLayout.LayoutParams(-1, -1));

        TextView nw = Ui.pill(this, "New chat", t.accent, t.ink, t);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2); nl.topMargin = Ui.dp(this, 12);
        col.addView(nw, nl);
        nw.setOnClickListener(v -> go(new Intent(this, NewChatActivity.class)));
        setContentView(col);

        if (stream != null && (type == null || type.startsWith("image/"))) {
            what.setText("A picture" + (text != null ? " and words" : "") + " to send");
            bg(() -> { Uri u = copy(stream); ui(() -> picture = u); });
        } else if (stream != null) {
            what.setText("Only pictures and words can be shared into a text.");
        } else what.setText(text == null ? "" : "\u201C" + text + "\u201D");

        if (isDefault(this)) bg(() -> {
            List<Data.Convo> got = Data.convos(this);
            for (Data.Convo v : got) v.title(this);
            ui(() -> { convos.clear(); convos.addAll(got); adapter.notifyDataSetChanged(); });
        });
    }

    /** keep our own copy, since the other app's permission to read it can end */
    private Uri copy(Uri u) {
        try (InputStream is = getContentResolver().openInputStream(u)) {
            if (is == null) return null;
            File f = PduFiles.file(this, "share_" + System.currentTimeMillis() + ".img");
            try (FileOutputStream os = new FileOutputStream(f)) {
                byte[] buf = new byte[65536]; int n;
                while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
            }
            return Uri.fromFile(f);
        } catch (Exception e) { return null; }
    }

    private void go(Intent next) {
        if (text != null) next.putExtra(Intent.EXTRA_TEXT, text);
        if (picture != null) next.putExtra("share_pic", picture.toString());
        startActivity(next);
        finish();
    }

    private final class Adapter extends BaseAdapter {
        public int getCount() { return convos.size(); }
        public Object getItem(int i) { return convos.get(i); }
        public long getItemId(int i) { return convos.get(i).thread; }
        public View getView(int i, View cv, ViewGroup parent) {
            Data.Convo v = convos.get(i);
            LinearLayout row = new LinearLayout(ShareActivity.this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pad = Ui.dp(ShareActivity.this, 10);
            row.setPadding(pad, pad, pad, pad);
            row.setBackground(Ui.press(Ui.box(t.theirs, Ui.dp(ShareActivity.this, 14), t.ink, Ui.dp(ShareActivity.this, 3)), t.ink));
            String title = v.title(ShareActivity.this);
            String key = v.addresses.isEmpty() ? "" : v.addresses.get(0);
            row.addView(Ui.avatar(ShareActivity.this, title, 40, t, Ui.personColor(t, key)));
            TextView n = Ui.title(ShareActivity.this, title, 20, t.textOn(t.theirs));
            n.setSingleLine(true); n.setEllipsize(TextUtils.TruncateAt.END);
            n.setPadding(Ui.dp(ShareActivity.this, 12), 0, 0, 0);
            row.addView(n, Ui.weight());
            row.setOnClickListener(x -> go(new Intent(ShareActivity.this, ChatActivity.class).putExtra("thread", v.thread)));
            return row;
        }
    }
}
