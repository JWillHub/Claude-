package io.github.jwillhub.mail;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.mail.internet.InternetAddress;

/** Write, reply, reply all and forward. Nothing goes out until Send is tapped. */
public class ComposeActivity extends Activity {
    static final String EXTRA_PROFILE = "profile", EXTRA_MODE = "mode";
    static final int MODE_NEW = 0, MODE_REPLY = 1, MODE_REPLY_ALL = 2, MODE_FORWARD = 3;
    private static final int PICK = 7;

    /** the message being answered, handed over from the reading screen */
    static Mail.Full source;

    private Account account;
    private Mail.Full orig;
    private int mode;
    private EditText to, cc, bcc, subject, body;
    private View ccRows;
    private TextView send;
    private LinearLayout files;
    private View filesScroll;
    private final List<Uri> picked = new ArrayList<>();
    private final List<Mail.Attachment> carried = new ArrayList<>();
    private String startText = "";
    private boolean sending;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.edgeToEdge(this);
        String p = getIntent().getStringExtra(EXTRA_PROFILE);
        if (p == null) p = App.lastProfile(this);
        account = Account.load(this, p);
        if (account == null) {
            String other = Account.GMAIL.equals(p) ? Account.OUTLOOK : Account.GMAIL;
            account = Account.load(this, other);
        }
        if (account == null) {
            Toast.makeText(this, "Set up Gmail or Outlook first.", Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        mode = getIntent().getIntExtra(EXTRA_MODE, MODE_NEW);
        orig = mode == MODE_NEW ? null : source;
        source = null;
        if (orig == null) mode = MODE_NEW;
        build();
        fill();
        startText = snapshot();
    }

    private void build() {
        Context c = this;
        LinearLayout col = Ui.column(c);
        col.setBackgroundColor(Color.BLACK);
        Ui.insets(col);

        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10));
        View close = Ui.iconButton(c, Icon.Kind.CLOSE, 44);
        close.setContentDescription("Close");
        close.setOnClickListener(v -> onBackPressed());
        top.addView(close);
        LinearLayout who = Ui.column(c);
        who.addView(Ui.text(c, mode == MODE_FORWARD ? "Forward" : mode == MODE_NEW ? "New message" : "Reply", 16, Ui.INK, 800));
        who.addView(Ui.line(c, "From " + account.email, 12, Ui.FAINT, 500), Ui.margins(c, Ui.lp(-2, -2), 0, 2, 0, 0));
        LinearLayout.LayoutParams wp = Ui.lpw(1);
        wp.leftMargin = Ui.dp(c, 12);
        top.addView(who, wp);
        View clip = Ui.iconButton(c, Icon.Kind.CLIP, 44);
        clip.setContentDescription("Attach a file");
        clip.setOnClickListener(v -> pick());
        top.addView(clip);
        send = Ui.button(c, "Send", true);
        send.setPadding(Ui.dp(c, 20), Ui.dp(c, 11), Ui.dp(c, 20), Ui.dp(c, 11));
        send.setOnClickListener(v -> send());
        LinearLayout.LayoutParams sp = Ui.lp(-2, -2);
        sp.leftMargin = Ui.dp(c, 10);
        top.addView(send, sp);
        col.addView(top);

        LinearLayout head = Ui.column(c);
        head.setBackground(Ui.glass(c, 24));
        head.setPadding(Ui.dp(c, 6), Ui.dp(c, 2), Ui.dp(c, 6), Ui.dp(c, 2));
        to = field(head, "To", true);
        TextView more = Ui.text(c, "Cc  Bcc", 13, Ui.ACCENT, 700);
        more.setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8));
        LinearLayout toRow = (LinearLayout) to.getParent();
        toRow.addView(more);
        LinearLayout ccBox = Ui.column(c);
        cc = field(ccBox, "Cc", true);
        bcc = field(ccBox, "Bcc", true);
        ccBox.setVisibility(View.GONE);
        ccRows = ccBox;
        more.setOnClickListener(v -> { ccRows.setVisibility(View.VISIBLE); more.setVisibility(View.GONE); cc.requestFocus(); });
        head.addView(ccBox);
        subject = field(head, "Subject", false);
        ((View) subject.getParent().getParent()).findViewWithTag("line").setVisibility(View.GONE);
        col.addView(head, Ui.margins(c, Ui.lp(-1, -2), 12, 0, 12, 10));

        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        files = Ui.row(c);
        files.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0);
        hs.addView(files);
        hs.setVisibility(View.GONE);
        filesScroll = hs;
        col.addView(hs, Ui.margins(c, Ui.lp(-1, -2), 0, 0, 0, 10));

        body = new EditText(c);
        body.setBackground(Ui.glass(c, 24));
        body.setTextColor(Ui.INK);
        body.setHintTextColor(0x66EEF2FA);
        body.setHint("Write your message");
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        body.setTypeface(Ui.font(c, 500));
        body.setGravity(Gravity.TOP | Gravity.START);
        body.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        body.setPadding(Ui.dp(c, 18), Ui.dp(c, 16), Ui.dp(c, 18), Ui.dp(c, 16));
        body.setLineSpacing(0, 1.25f);
        LinearLayout.LayoutParams bp = Ui.margins(c, Ui.lp(-1, 0), 12, 0, 12, 12);
        bp.weight = 1;
        col.addView(body, bp);
        setContentView(col);
    }

    private EditText field(LinearLayout parent, String label, boolean email) {
        Context c = this;
        LinearLayout wrap = Ui.column(c);
        LinearLayout r = Ui.row(c);
        TextView l = Ui.text(c, label, 14, Ui.FAINT, 600);
        l.setMinWidth(Ui.dp(c, 64));
        l.setPadding(Ui.dp(c, 12), 0, 0, 0);
        r.addView(l);
        EditText e = new EditText(c);
        e.setBackground(null);
        e.setTextColor(Ui.INK);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setTypeface(Ui.font(c, 600));
        e.setSingleLine(!email);
        if (email) { e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS | InputType.TYPE_TEXT_FLAG_MULTI_LINE); e.setMaxLines(4); }
        else e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setPadding(Ui.dp(c, 4), Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 14));
        e.setContentDescription(label);
        l.setOnClickListener(v -> { e.requestFocus(); ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(e, 0); });
        r.addView(e, Ui.lpw(1));
        wrap.addView(r);
        View line = new View(c);
        line.setTag("line");
        line.setBackgroundColor(Ui.LINE);
        wrap.addView(line, Ui.margins(c, Ui.lp(-1, Math.max(1, Ui.dp(c, 1))), 12, 0, 12, 0));
        parent.addView(wrap);
        return e;
    }

    private void fill() {
        Uri data = getIntent().getData();
        if (data != null && "mailto".equalsIgnoreCase(data.getScheme())) {
            String s = data.getSchemeSpecificPart();
            int q = s.indexOf('?');
            to.setText(Uri.decode(q >= 0 ? s.substring(0, q) : s));
            Uri u = Uri.parse("mailto://x?" + (q >= 0 ? s.substring(q + 1) : ""));
            if (u.getQueryParameter("subject") != null) subject.setText(u.getQueryParameter("subject"));
            if (u.getQueryParameter("body") != null) body.setText(u.getQueryParameter("body"));
            if (u.getQueryParameter("cc") != null) { cc.setText(u.getQueryParameter("cc")); ccRows.setVisibility(View.VISIBLE); }
        }
        if (orig == null) { (to.getText().length() == 0 ? to : body).requestFocus(); return; }
        String s = orig.subject;
        if (mode == MODE_FORWARD) {
            subject.setText(s.toLowerCase().startsWith("fwd:") ? s : "Fwd: " + s);
            body.setText("\n\n---------- Forwarded message ----------\nFrom: " + orig.who() + " <" + orig.fromAddr + ">\nDate: " + Mail.full(orig.date)
                    + "\nSubject: " + orig.subject + "\nTo: " + orig.to + (orig.cc.isEmpty() ? "" : "\nCc: " + orig.cc) + "\n\n" + orig.plain().trim());
            carried.addAll(orig.files);
            drawFiles();
            to.requestFocus();
        } else {
            subject.setText(s.toLowerCase().startsWith("re:") ? s : "Re: " + s);
            to.setText(orig.replyTo.isEmpty() ? orig.fromAddr : orig.replyTo);
            if (mode == MODE_REPLY_ALL) {
                Set<String> others = new LinkedHashSet<>();
                addAll(others, orig.to);
                others.remove(to.getText().toString().toLowerCase());
                Set<String> ccs = new LinkedHashSet<>();
                addAll(ccs, orig.cc);
                String t = to.getText().toString();
                for (String o : others) t += ", " + o;
                to.setText(t);
                if (!ccs.isEmpty()) { cc.setText(String.join(", ", ccs)); ccRows.setVisibility(View.VISIBLE); }
            }
            StringBuilder q = new StringBuilder("\n\nOn ").append(Mail.full(orig.date)).append(", ").append(orig.who()).append(" wrote:\n");
            for (String line : orig.plain().trim().split("\n", -1)) q.append("> ").append(line).append('\n');
            body.setText(q.toString());
            body.requestFocus();
            body.setSelection(0);
        }
    }

    /** the addresses in a list, leaving out this account's own address */
    private void addAll(Set<String> out, String list) {
        if (list == null || list.isEmpty()) return;
        try {
            for (InternetAddress a : InternetAddress.parse(list, false)) {
                String e = a.getAddress();
                if (e != null && !e.equalsIgnoreCase(account.email)) out.add(e.toLowerCase());
            }
        } catch (Exception ignored) { }
    }

    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, PICK);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK || res != RESULT_OK || data == null) return;
        if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount(); i++) picked.add(data.getClipData().getItemAt(i).getUri());
        else if (data.getData() != null) picked.add(data.getData());
        drawFiles();
    }

    private void drawFiles() {
        files.removeAllViews();
        for (Uri u : new ArrayList<>(picked)) files.addView(chip(Mail.fileName(this, u), Mail.fileSize(this, u), () -> { picked.remove(u); drawFiles(); }));
        for (Mail.Attachment at : new ArrayList<>(carried)) files.addView(chip(at.name, (long) (at.size * 0.74), () -> { carried.remove(at); drawFiles(); }));
        filesScroll.setVisibility(files.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    private View chip(String name, long size, Runnable remove) {
        Context c = this;
        LinearLayout ch = Ui.row(c);
        ch.setBackground(Ui.glass(c, 16));
        ch.setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 6), Ui.dp(c, 8));
        Icon i = new Icon(c, Icon.Kind.CLIP);
        ch.addView(i, Ui.lp(Ui.dp(c, 16), Ui.dp(c, 16)));
        TextView n = Ui.line(c, name + (size > 0 ? "  \u00b7  " + ReadActivity.size((long) (size / 0.74)) : ""), 13, Ui.INK, 600);
        n.setMaxWidth(Ui.dp(c, 220));
        LinearLayout.LayoutParams np = Ui.lp(-2, -2);
        np.leftMargin = Ui.dp(c, 8);
        ch.addView(n, np);
        Icon x = new Icon(c, Icon.Kind.CLOSE);
        x.setContentDescription("Remove " + name);
        x.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
        x.setOnClickListener(v -> remove.run());
        ch.addView(x, Ui.lp(Ui.dp(c, 32), Ui.dp(c, 32)));
        LinearLayout.LayoutParams lp = Ui.lp(-2, -2);
        lp.rightMargin = Ui.dp(c, 8);
        ch.setLayoutParams(lp);
        return ch;
    }

    private String snapshot() {
        return to.getText() + "\u0001" + cc.getText() + "\u0001" + bcc.getText() + "\u0001" + subject.getText() + "\u0001" + body.getText() + "\u0001" + picked.size();
    }

    private void send() {
        if (sending) return;
        String t = to.getText().toString().trim();
        if (t.isEmpty()) { Ui.alert(this, "Who is it to?", "Add at least one address in To."); return; }
        for (EditText e : new EditText[]{to, cc, bcc}) {
            String v = e.getText().toString().trim();
            if (v.isEmpty()) continue;
            try {
                InternetAddress[] as = InternetAddress.parse(v.replace(';', ','), true);
                for (InternetAddress a : as) if (a.getAddress() == null || !a.getAddress().contains("@")) throw new Exception();
            } catch (Exception ex) {
                Ui.alert(this, "Check the address", "\u201c" + v + "\u201d doesn't look like an email address."); return;
            }
        }
        Mail.Outgoing o = new Mail.Outgoing();
        o.to = t; o.cc = cc.getText().toString().trim(); o.bcc = bcc.getText().toString().trim();
        o.subject = subject.getText().toString();
        o.body = body.getText().toString();
        o.files.addAll(picked);
        if (orig != null && mode != MODE_FORWARD) { o.inReplyTo = orig.messageId; o.references = orig.references; }
        if (orig != null && mode == MODE_FORWARD && !carried.isEmpty()) { o.fwdRole = orig.role; o.fwdUid = orig.uid; o.fwdFiles.addAll(carried); }
        if (o.subject.trim().isEmpty()) {
            Ui.confirm(this, "Send without a subject?", "This message has no subject.", "Send", () -> go(o));
            return;
        }
        go(o);
    }

    private void go(Mail.Outgoing o) {
        sending = true;
        send.setText("Sending\u2026");
        send.setAlpha(.7f);
        Mail m = Mail.of(this, account);
        m.run(() -> { m.send(o); return true; }, (ok, err) -> {
            sending = false;
            send.setText("Send");
            send.setAlpha(1f);
            if (isFinishing()) return;
            if (err != null) { Ui.alert(this, "It didn't send", Mail.explain(account, err)); return; }
            Toast.makeText(this, "Sent", Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    @Override public void onBackPressed() {
        if (sending) { Toast.makeText(this, "Still sending\u2026", Toast.LENGTH_SHORT).show(); return; }
        if (!snapshot().equals(startText)) Ui.confirm(this, "Throw this away?", "What you wrote isn't saved anywhere.", "Throw away", this::finish);
        else finish();
    }
}
