package io.github.jwillhub.messages;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Collections;
import java.util.List;

/** The Deleted folder: texts and chats you deleted, kept for Trash.DAYS days so they can be put back. */
public final class DeletedActivity extends Base {
    private LinearLayout rows;
    private TextView empty;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        Ui.fullScreen(col, t);
        LinearLayout box = Ui.joinedBox(this, t);
        col.addView(box, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout bar = Ui.bar(this, t);
        bar.setBackgroundColor(t.ink);
        int acc = t.accentOnInk();
        ImageView back = Ui.barIcon(this, "back", acc, "Back");
        bar.addView(back);
        back.setOnClickListener(v -> finish());
        TextView title = Ui.title(this, "Deleted", 30, acc);
        title.setPadding(Ui.dp(this, 4), Ui.dp(this, 3), 0, 0);
        bar.addView(title, Ui.weight());
        ImageView more = Ui.barIcon(this, "more", acc, "More");
        bar.addView(more);
        more.setOnClickListener(v -> menu());
        box.addView(bar);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 24));
        sv.addView(inner);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView note = Ui.text(this, "Deleted texts and chats wait here for " + Trash.DAYS + " days, then they're erased for good. Tap one to put it back.", 15, t.onPanel());
        note.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 12));
        inner.addView(note);
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        inner.addView(rows);
        empty = Ui.title(this, "Nothing deleted", 20, t.onPanel());
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, Ui.dp(this, 48), 0, 0);
        inner.addView(empty);
        setContentView(col);
    }

    @Override protected void onResume() { super.onResume(); load(); }
    @Override void onDataChanged() { load(); }

    private void load() {
        bg(() -> {
            if (isDefault(this)) Trash.purge(this);
            List<Trash.Item> list = Trash.items(this);
            Collections.sort(list, (a, b) -> Long.compare(b.at, a.at));
            ui(() -> show(list));
        });
    }

    private void show(List<Trash.Item> list) {
        rows.removeAllViews();
        empty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        for (Trash.Item it : list) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
            row.setBackground(Ui.press(Ui.box(t.theirs, Ui.dp(this, 18), t.ink, Ui.dp(this, 3)), t.ink));
            int fg = t.textOn(t.theirs);
            TextView who = Ui.title(this, TextUtils.isEmpty(it.who) ? "Unknown" : it.who, 20, fg);
            who.setSingleLine(true); who.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(who);
            String what = it.chat ? "Whole chat, " + it.count + (it.count == 1 ? " text" : " texts") + (TextUtils.isEmpty(it.words) ? "" : ". Last: " + it.words) : it.words;
            TextView w = Ui.text(this, what == null ? "" : what, 15, fg);
            w.setMaxLines(2); w.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(w);
            long days = (it.left() + 86_399_999L) / 86_400_000L;
            TextView left = Ui.text(this, days <= 1 ? "Erased for good within a day" : days + " days left", 13, Ui.withAlpha(fg, 0xB0));
            left.setPadding(0, Ui.dp(this, 4), 0, 0);
            row.addView(left);
            row.setContentDescription((it.chat ? "Deleted chat with " : "Deleted text from ") + it.who + ". " + what);
            row.setOnClickListener(v -> pick(it));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.dp(this, 10);
            rows.addView(row, lp);
        }
    }

    private void pick(Trash.Item it) {
        Ui.choose(this, t, it.chat ? "Chat with " + it.who : "Text from " + it.who, new String[]{"Put it back", "Delete forever"},
                new String[]{"retry", "trash"}, which -> {
                    if (which == 0) {
                        bg(() -> Trash.restore(this, it));
                        Toast.makeText(this, it.chat ? "Chat put back" : "Text put back", Toast.LENGTH_SHORT).show();
                    } else {
                        Ui.confirm(this, t, "Delete forever?", "It's erased from this phone and can't be brought back.", "Delete forever", () -> {
                            if (!isDefault(this)) { Toast.makeText(this, "Make Messages your texting app first", Toast.LENGTH_LONG).show(); return; }
                            bg(() -> Trash.forever(this, it));
                        });
                    }
                });
    }

    private void menu() {
        if (Trash.count(this) == 0) return;
        Ui.choose(this, t, null, new String[]{"Put everything back", "Empty the Deleted folder"}, new String[]{"retry", "trash"}, which -> {
            if (which == 0) bg(() -> Trash.restoreAll(this));
            else Ui.confirm(this, t, "Empty the Deleted folder?", "Everything in it is erased from this phone and can't be brought back.", "Empty it", () -> {
                if (!isDefault(this)) { Toast.makeText(this, "Make Messages your texting app first", Toast.LENGTH_LONG).show(); return; }
                bg(() -> Trash.emptyAll(this));
            });
        });
    }
}
