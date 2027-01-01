package io.github.jwillhub.mail;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/** One message: who it's from up top, the body in the glass card (it scrolls by itself), and Reply / Reply all / Forward. */
public class ReadActivity extends Activity {
    static final String EXTRA_PROFILE = "profile", EXTRA_ROLE = "role", EXTRA_UID = "uid";

    private Account account;
    private Mail mail;
    private String role;
    private long uid;
    private Mail.Full msg;

    private TextView subject, from, addr, date, to;
    private TextView avatar;
    private LinearLayout files;
    private View filesScroll;
    private WebView web;
    private ProgressBar spin;
    private TextView error;
    private View actions;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.edgeToEdge(this);
        account = Account.load(this, getIntent().getStringExtra(EXTRA_PROFILE));
        role = getIntent().getStringExtra(EXTRA_ROLE);
        uid = getIntent().getLongExtra(EXTRA_UID, 0);
        if (account == null || role == null) { finish(); return; }
        mail = Mail.of(this, account);
        build();
        load();
    }

    private void build() {
        Context c = this;
        LinearLayout col = Ui.column(c);
        col.setBackgroundColor(Color.BLACK);
        Ui.insets(col);

        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 8));
        View back = Ui.iconButton(c, Icon.Kind.BACK, 44);
        back.setContentDescription("Back");
        back.setOnClickListener(v -> finish());
        top.addView(back);
        TextView where = Ui.text(c, account.label() + (Mail.INBOX.equals(role) ? "" : " \u00b7 " + (Mail.SENT.equals(role) ? "Sent" : "Trash")), 14, Ui.FAINT, 600);
        LinearLayout.LayoutParams wp = Ui.lpw(1);
        wp.leftMargin = Ui.dp(c, 12);
        top.addView(where, wp);
        View unread = Ui.iconButton(c, Icon.Kind.UNREAD, 44);
        unread.setContentDescription("Mark unread");
        unread.setOnClickListener(v -> markUnread());
        top.addView(unread);
        View trash = Ui.iconButton(c, Icon.Kind.TRASH, 44);
        trash.setContentDescription(Mail.TRASH.equals(role) ? "Delete for good" : "Move to Trash");
        ((LinearLayout.LayoutParams) trash.getLayoutParams()).leftMargin = Ui.dp(c, 10);
        trash.setOnClickListener(v -> delete());
        top.addView(trash);
        col.addView(top);

        LinearLayout head = Ui.column(c);
        head.setBackground(Ui.glass(c, 24));
        head.setPadding(Ui.dp(c, 18), Ui.dp(c, 16), Ui.dp(c, 18), Ui.dp(c, 16));
        subject = Ui.text(c, "", 20, Ui.INK, 800);
        subject.setMaxLines(4);
        head.addView(subject);
        LinearLayout who = Ui.row(c);
        avatar = Ui.avatar(c, "", 38);
        who.addView(avatar, Ui.lp(Ui.dp(c, 38), Ui.dp(c, 38)));
        LinearLayout names = Ui.column(c);
        from = Ui.line(c, "", 15, Ui.INK, 700);
        addr = Ui.line(c, "", 13, Ui.DIM, 500);
        names.addView(from);
        names.addView(addr, Ui.margins(c, Ui.lp(-2, -2), 0, 2, 0, 0));
        LinearLayout.LayoutParams np = Ui.lpw(1);
        np.leftMargin = Ui.dp(c, 12);
        who.addView(names, np);
        date = Ui.text(c, "", 12, Ui.FAINT, 500);
        date.setGravity(Gravity.END);
        date.setMaxWidth(Ui.dp(c, 110));
        who.addView(date);
        head.addView(who, Ui.margins(c, Ui.lp(-1, -2), 0, 14, 0, 0));
        to = Ui.text(c, "", 13, Ui.FAINT, 500);
        to.setMaxLines(2);
        to.setEllipsize(android.text.TextUtils.TruncateAt.END);
        to.setOnClickListener(v -> to.setMaxLines(to.getMaxLines() == 2 ? 30 : 2));
        head.addView(to, Ui.margins(c, Ui.lp(-1, -2), 0, 10, 0, 0));
        col.addView(head, Ui.margins(c, Ui.lp(-1, -2), 12, 0, 12, 10));

        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        files = Ui.row(c);
        files.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0);
        hs.addView(files);
        hs.setVisibility(View.GONE);
        filesScroll = hs;
        col.addView(hs, Ui.margins(c, Ui.lp(-1, -2), 0, 0, 0, 10));

        FrameLayout card = new FrameLayout(c);
        card.setBackground(Ui.glass(c, 24));
        card.setClipToOutline(true);
        card.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0);
        web = new WebView(c);
        web.setBackgroundColor(Color.TRANSPARENT);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(false);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setAlgorithmicDarkeningAllowed(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setTextZoom(100);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                openLink(r.getUrl());
                return true;
            }
        });
        web.setVisibility(View.INVISIBLE);
        card.addView(web, new FrameLayout.LayoutParams(-1, -1));
        spin = new ProgressBar(c);
        card.addView(spin, new FrameLayout.LayoutParams(Ui.dp(c, 36), Ui.dp(c, 36), Gravity.CENTER));
        error = Ui.text(c, "", 15, Ui.DANGER, 600);
        error.setGravity(Gravity.CENTER);
        error.setPadding(Ui.dp(c, 18), 0, Ui.dp(c, 18), 0);
        error.setVisibility(View.GONE);
        error.setOnClickListener(v -> load());
        card.addView(error, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        LinearLayout.LayoutParams cardLp = Ui.margins(c, Ui.lp(-1, 0), 12, 0, 12, 10);
        cardLp.weight = 1;
        col.addView(card, cardLp);

        LinearLayout bar = Ui.row(c);
        bar.setBackground(Ui.glass(c, 22));
        bar.setPadding(Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6));
        addAction(bar, Icon.Kind.REPLY, "Reply", v -> reply(ComposeActivity.MODE_REPLY));
        addAction(bar, Icon.Kind.REPLY_ALL, "Reply all", v -> reply(ComposeActivity.MODE_REPLY_ALL));
        addAction(bar, Icon.Kind.FORWARD, "Forward", v -> reply(ComposeActivity.MODE_FORWARD));
        bar.setAlpha(.4f);
        bar.setEnabled(false);
        actions = bar;
        col.addView(bar, Ui.margins(c, Ui.lp(-1, -2), 12, 0, 12, 12));
        setContentView(col);
    }

    private void addAction(LinearLayout bar, Icon.Kind k, String label, View.OnClickListener l) {
        Context c = this;
        LinearLayout b = Ui.row(c);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, Ui.dp(c, 11), 0, Ui.dp(c, 11));
        b.setBackground(Ui.press(null));
        Icon i = new Icon(c, k);
        b.addView(i, Ui.lp(Ui.dp(c, 20), Ui.dp(c, 20)));
        TextView t = Ui.text(c, label, 14, Ui.INK, 700);
        LinearLayout.LayoutParams tp = Ui.lp(-2, -2);
        tp.leftMargin = Ui.dp(c, 8);
        b.addView(t, tp);
        b.setOnClickListener(v -> { if (msg != null) l.onClick(v); });
        b.setContentDescription(label);
        bar.addView(b, Ui.lpw(1));
    }

    private void load() {
        spin.setVisibility(View.VISIBLE);
        error.setVisibility(View.GONE);
        mail.run(() -> mail.open(role, uid), (m, err) -> {
            if (isFinishing() || isDestroyed()) return;
            spin.setVisibility(View.GONE);
            if (err != null) { error.setText(Mail.explain(account, err) + "\n\nTap to try again."); error.setVisibility(View.VISIBLE); return; }
            msg = m;
            show();
        });
    }

    private void show() {
        subject.setText(msg.subject.isEmpty() ? "(no subject)" : msg.subject);
        from.setText(msg.who().isEmpty() ? "(no sender)" : msg.who());
        addr.setText(msg.fromAddr);
        addr.setVisibility(msg.fromName.isEmpty() ? View.GONE : View.VISIBLE);
        avatar.setText(Ui.initials(msg.who()));
        date.setText(Mail.full(msg.date));
        String t = "To " + (msg.to.isEmpty() ? "(nobody listed)" : msg.to) + (msg.cc.isEmpty() ? "" : "\nCc " + msg.cc);
        to.setText(t);
        files.removeAllViews();
        for (Mail.Attachment at : msg.files) files.addView(chip(at));
        filesScroll.setVisibility(msg.files.isEmpty() ? View.GONE : View.VISIBLE);
        web.loadDataWithBaseURL(msg.html == null ? "file:///android_asset/" : "about:blank", msg.page, "text/html", "utf-8", null);
        web.setVisibility(View.VISIBLE);
        actions.setAlpha(1f);
        actions.setEnabled(true);
    }

    private View chip(Mail.Attachment at) {
        Context c = this;
        LinearLayout ch = Ui.row(c);
        ch.setBackground(Ui.press(Ui.glass(c, 16)));
        ch.setPadding(Ui.dp(c, 12), Ui.dp(c, 9), Ui.dp(c, 14), Ui.dp(c, 9));
        Icon i = new Icon(c, Icon.Kind.CLIP);
        ch.addView(i, Ui.lp(Ui.dp(c, 16), Ui.dp(c, 16)));
        LinearLayout t = Ui.column(c);
        TextView n = Ui.line(c, at.name, 14, Ui.INK, 700);
        n.setMaxWidth(Ui.dp(c, 200));
        t.addView(n);
        t.addView(Ui.text(c, size(at.size) + "  \u00b7  Tap to save", 12, Ui.FAINT, 500));
        LinearLayout.LayoutParams tp = Ui.lp(-2, -2);
        tp.leftMargin = Ui.dp(c, 8);
        ch.addView(t, tp);
        ch.setOnClickListener(v -> saveFile(at));
        LinearLayout.LayoutParams lp = Ui.lp(-2, -2);
        lp.rightMargin = Ui.dp(c, 8);
        ch.setLayoutParams(lp);
        return ch;
    }

    static String size(long b) {
        if (b <= 0) return "";
        // mail servers report the encoded size, about a third bigger than the file
        double real = b * 0.74;
        if (real < 1024 * 1024) return Math.max(1, Math.round(real / 1024)) + " KB";
        return String.format(java.util.Locale.US, "%.1f MB", real / 1024 / 1024);
    }

    private void saveFile(Mail.Attachment at) {
        Toast.makeText(this, "Saving " + at.name + "\u2026", Toast.LENGTH_SHORT).show();
        mail.run(() -> mail.save(role, uid, at), (uri, err) -> {
            if (isFinishing()) return;
            if (err != null) { Ui.alert(this, "Couldn't save it", Mail.explain(account, err)); return; }
            Toast.makeText(this, "Saved to Downloads", Toast.LENGTH_SHORT).show();
            try {
                startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, at.type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, "No app on the phone opens this kind of file. It's in Downloads.", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void openLink(Uri u) {
        String s = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
        try {
            if (s.equals("mailto")) startActivity(new Intent(this, ComposeActivity.class).setData(u).putExtra(ComposeActivity.EXTRA_PROFILE, account.id));
            else if (s.equals("http") || s.equals("https") || s.equals("tel")) startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Exception ignored) { }
    }

    private void markUnread() {
        mail.run(() -> { mail.setSeen(role, uid, false); return true; }, (ok, err) -> {
            if (err != null) { Ui.alert(this, "Couldn't mark it unread", Mail.explain(account, err)); return; }
            Toast.makeText(this, "Marked unread", Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void delete() {
        Runnable go = () -> mail.run(() -> { mail.delete(role, uid); return true; }, (ok, err) -> {
            if (err != null) { Ui.alert(this, "Couldn't delete it", Mail.explain(account, err)); return; }
            Toast.makeText(this, Mail.TRASH.equals(role) ? "Deleted" : "Moved to Trash", Toast.LENGTH_SHORT).show();
            finish();
        });
        if (Mail.TRASH.equals(role)) Ui.confirm(this, "Delete for good?", "This message is already in the Trash. Deleting it here removes it for good.", "Delete", go);
        else go.run();
    }

    private void reply(int mode) {
        Intent i = new Intent(this, ComposeActivity.class)
                .putExtra(ComposeActivity.EXTRA_PROFILE, account.id)
                .putExtra(ComposeActivity.EXTRA_MODE, mode);
        ComposeActivity.source = msg;
        startActivity(i);
    }

    @Override protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
