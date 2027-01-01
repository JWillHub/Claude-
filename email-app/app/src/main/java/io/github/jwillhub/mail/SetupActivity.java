package io.github.jwillhub.mail;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Adds a profile. Gmail: an app password Josh makes in his Google account.
 * Outlook: Microsoft's own sign-in page, once his organization has approved the app.
 */
public class SetupActivity extends Activity {
    static final String EXTRA_PROFILE = "profile";
    static final String IT_ASK = "Please register a mobile app for me in Microsoft Entra so I can read my work mail in an email app on my phone:\n"
            + "- Platform: Mobile and desktop applications, with \"Allow public client flows\" turned on\n"
            + "- Delegated permissions (Office 365 Exchange Online): IMAP.AccessAsUser.All and SMTP.Send, plus offline_access, openid, email, profile\n"
            + "- IMAP and SMTP AUTH turned on for my mailbox\n"
            + "Then send me the app's Application (client) ID.";

    private String profile;
    private LinearLayout col;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean polling;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.edgeToEdge(this);
        profile = getIntent().getStringExtra(EXTRA_PROFILE);
        if (profile == null) profile = Account.GMAIL;
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.BLACK);
        sv.setFillViewport(true);
        Ui.insets(sv);
        col = Ui.column(this);
        col.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 30));
        sv.addView(col);
        setContentView(sv);
        draw();
    }

    @Override protected void onDestroy() { polling = false; super.onDestroy(); }

    private void draw() {
        col.removeAllViews();
        Context c = this;
        LinearLayout top = Ui.row(c);
        View back = Ui.iconButton(c, Icon.Kind.BACK, 44);
        back.setContentDescription("Back");
        back.setOnClickListener(v -> finish());
        top.addView(back);
        col.addView(top, Ui.margins(c, Ui.lp(-1, -2), 0, 0, 0, 16));
        if (Account.GMAIL.equals(profile)) gmail(); else outlook();
    }

    private TextView title(String s) {
        TextView t = Ui.text(this, s, 26, Ui.INK, 800);
        col.addView(t, Ui.margins(this, Ui.lp(-1, -2), 4, 0, 4, 8));
        return t;
    }

    private TextView para(String s) {
        TextView t = Ui.text(this, s, 15, Ui.DIM, 500);
        col.addView(t, Ui.margins(this, Ui.lp(-1, -2), 4, 0, 4, 14));
        return t;
    }

    private LinearLayout step(int n, String what, String button, String url) {
        Context c = this;
        LinearLayout card = Ui.column(c);
        card.setBackground(Ui.glass(c, 22));
        card.setPadding(Ui.dp(c, 16), Ui.dp(c, 14), Ui.dp(c, 16), Ui.dp(c, 14));
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.TOP);
        TextView num = Ui.text(c, String.valueOf(n), 14, Color.WHITE, 800);
        num.setGravity(Gravity.CENTER);
        num.setBackground(Ui.glow(c, 14));
        r.addView(num, Ui.lp(Ui.dp(c, 28), Ui.dp(c, 28)));
        TextView t = Ui.text(c, what, 15, Ui.INK, 600);
        LinearLayout.LayoutParams tp = Ui.lpw(1);
        tp.leftMargin = Ui.dp(c, 12);
        r.addView(t, tp);
        card.addView(r);
        if (button != null) {
            TextView b = Ui.button(c, button, false);
            b.setOnClickListener(v -> open(url));
            card.addView(b, Ui.margins(c, Ui.lp(-1, -2), 0, 12, 0, 0));
        }
        col.addView(card, Ui.margins(c, Ui.lp(-1, -2), 0, 0, 0, 10));
        return card;
    }

    private void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { Toast.makeText(this, "Couldn't open the browser.", Toast.LENGTH_SHORT).show(); }
    }

    // ------------------------------------------------------------------ Gmail

    private void gmail() {
        Context c = this;
        title("Add your Gmail");
        para("Google lets other email apps in with an app password: a 16-letter code just for this app. Your normal Google password never goes in here.");
        step(1, "Turn on 2-Step Verification in your Google account, if it isn't on already.", "Open Google 2-Step Verification", "https://myaccount.google.com/signinoptions/twosv");
        step(2, "Open App passwords, type Glass Mail as the name and tap Create. Google shows 16 letters.", "Open App passwords", "https://myaccount.google.com/apppasswords");
        step(3, "Copy the 16 letters, come back here and paste them below.", null, null);
        EditText email = Ui.input(c, "Your Gmail address", false);
        email.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        col.addView(email, Ui.margins(c, Ui.lp(-1, -2), 0, 10, 0, 10));
        EditText pw = Ui.input(c, "App password (16 letters)", true);
        col.addView(pw, Ui.margins(c, Ui.lp(-1, -2), 0, 0, 0, 14));
        TextView go = Ui.button(c, "Sign in", true);
        col.addView(go, Ui.lp(-1, -2));
        TextView msg = Ui.text(c, "", 14, Ui.DIM, 600);
        col.addView(msg, Ui.margins(c, Ui.lp(-1, -2), 4, 14, 4, 0));
        go.setOnClickListener(v -> {
            String e = email.getText().toString().trim();
            String p = pw.getText().toString().replace(" ", "").trim();
            if (!e.contains("@")) { msg.setTextColor(Ui.DANGER); msg.setText("Type your full Gmail address."); return; }
            if (p.length() < 16) { msg.setTextColor(Ui.DANGER); msg.setText("The app password is 16 letters. Paste all of it."); return; }
            Account a = Account.gmail(e, p);
            go.setEnabled(false);
            go.setText("Signing in\u2026");
            msg.setTextColor(Ui.DIM);
            msg.setText("");
            check(a, () -> { go.setEnabled(true); go.setText("Sign in"); }, msg);
        });
    }

    /** tries the account before saving it, so a typo shows up here and not later */
    private void check(Account a, Runnable reset, TextView msg) {
        Mail.drop(a.id);
        Mail m = Mail.of(this, a);
        m.run(() -> { m.test(); return true; }, (ok, err) -> {
            if (isFinishing()) return;
            reset.run();
            if (err != null) { Mail.drop(a.id); msg.setTextColor(Ui.DANGER); msg.setText(Mail.explain(a, err)); return; }
            a.save(this);
            Cache.clear(this, a.id);
            App.setLastProfile(this, a.id);
            Toast.makeText(this, a.label() + " is ready", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, MainActivity.class).putExtra(MainActivity.EXTRA_PROFILE, a.id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
            finish();
        });
    }

    // ------------------------------------------------------------------ Outlook

    private void outlook() {
        Context c = this;
        title("Add your work Outlook");
        String id = App.outlookClientId(this);
        if (id.isEmpty()) {
            para("Microsoft only lets a work account into an app that the organization has approved. So The Guidance Center\u2019s IT has to register this app once and give you its app ID. Your password still only goes into Microsoft\u2019s own sign-in page, never into this app.");
            LinearLayout card = step(1, "Send IT this request (the button copies it).", null, null);
            TextView ask = Ui.text(c, IT_ASK, 13, Ui.DIM, 500);
            card.addView(ask, Ui.margins(c, Ui.lp(-1, -2), 0, 12, 0, 0));
            TextView copy = Ui.button(c, "Copy the request", false);
            copy.setOnClickListener(v -> { copy(IT_ASK); Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show(); });
            card.addView(copy, Ui.margins(c, Ui.lp(-1, -2), 0, 12, 0, 0));
            step(2, "When IT sends the Application (client) ID, paste it here.", null, null);
            EditText e = Ui.input(c, "Application (client) ID", false);
            col.addView(e, Ui.margins(c, Ui.lp(-1, -2), 0, 10, 0, 14));
            TextView save = Ui.button(c, "Save the app ID", true);
            col.addView(save, Ui.lp(-1, -2));
            TextView msg = Ui.text(c, "", 14, Ui.DANGER, 600);
            col.addView(msg, Ui.margins(c, Ui.lp(-1, -2), 4, 14, 4, 0));
            save.setOnClickListener(v -> {
                String s = e.getText().toString().trim();
                if (!s.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
                    msg.setText("An app ID looks like 1a2b3c4d-1234-5678-9abc-1a2b3c4d5e6f. Check it and paste it again.");
                    return;
                }
                App.setOutlookClientId(this, s);
                draw();
            });
            return;
        }
        para("You\u2019ll sign in on Microsoft\u2019s own page. This app shows a short code, you type it there, and then sign in with your work account as usual.");
        TextView go = Ui.button(c, "Sign in with Microsoft", true);
        col.addView(go, Ui.margins(c, Ui.lp(-1, -2), 0, 6, 0, 14));
        LinearLayout codeBox = Ui.column(c);
        codeBox.setVisibility(View.GONE);
        col.addView(codeBox);
        TextView msg = Ui.text(c, "", 14, Ui.DIM, 600);
        col.addView(msg, Ui.margins(c, Ui.lp(-1, -2), 4, 4, 4, 14));
        TextView change = Ui.text(c, "Use a different app ID", 14, Ui.ACCENT, 700);
        change.setPadding(Ui.dp(c, 4), Ui.dp(c, 12), Ui.dp(c, 4), Ui.dp(c, 12));
        change.setOnClickListener(v -> { polling = false; App.setOutlookClientId(this, ""); draw(); });
        col.addView(change);
        go.setOnClickListener(v -> {
            go.setEnabled(false);
            go.setText("Asking Microsoft\u2026");
            msg.setTextColor(Ui.DIM);
            msg.setText("");
            new Thread(() -> {
                try {
                    Ms.Device d = Ms.start(id);
                    main.post(() -> { go.setVisibility(View.GONE); showCode(codeBox, d, msg); poll(id, d, msg, go); });
                } catch (Exception ex) {
                    main.post(() -> { go.setEnabled(true); go.setText("Sign in with Microsoft"); msg.setTextColor(Ui.DANGER); msg.setText(Mail.explain(null, ex)); });
                }
            }).start();
        });
    }

    private void showCode(LinearLayout box, Ms.Device d, TextView msg) {
        Context c = this;
        box.removeAllViews();
        box.setVisibility(View.VISIBLE);
        LinearLayout card = Ui.column(c);
        card.setBackground(Ui.glass(c, 24));
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(Ui.dp(c, 18), Ui.dp(c, 18), Ui.dp(c, 18), Ui.dp(c, 18));
        card.addView(Ui.text(c, "Your code", 14, Ui.FAINT, 600));
        TextView code = Ui.text(c, d.userCode, 34, Color.WHITE, 800);
        code.setLetterSpacing(.12f);
        card.addView(code, Ui.margins(c, Ui.lp(-2, -2), 0, 8, 0, 14));
        TextView open = Ui.button(c, "Copy the code and open Microsoft", true);
        open.setOnClickListener(v -> { copy(d.userCode); open(d.url); });
        card.addView(open, Ui.lp(-1, -2));
        card.addView(Ui.text(c, "Paste the code there, sign in with your work account, then come back here.", 13, Ui.DIM, 500), Ui.margins(c, Ui.lp(-1, -2), 0, 12, 0, 0));
        box.addView(card, Ui.margins(c, Ui.lp(-1, -2), 0, 0, 0, 12));
        msg.setText("Waiting for you to sign in on Microsoft\u2019s page\u2026");
    }

    private void poll(String id, Ms.Device d, TextView msg, TextView go) {
        polling = true;
        new Thread(() -> {
            while (polling && System.currentTimeMillis() < d.expiresAt) {
                try { Thread.sleep(d.interval * 1000L); } catch (InterruptedException e) { return; }
                try {
                    String[] r = Ms.poll(this, id, d);
                    polling = false;
                    main.post(() -> {
                        if (r[0].isEmpty()) { msg.setTextColor(Ui.DANGER); msg.setText("Signed in, but Microsoft didn't say which address. Ask IT to add the email permission."); return; }
                        Account a = Account.outlook(r[0], r[1]);
                        msg.setTextColor(Ui.DIM);
                        msg.setText("Signed in as " + r[0] + ". Checking your mailbox\u2026");
                        check(a, () -> { }, msg);
                    });
                    return;
                } catch (Ms.Pending p) {
                    // still waiting
                } catch (Exception e) {
                    polling = false;
                    main.post(() -> { msg.setTextColor(Ui.DANGER); msg.setText(Mail.explain(null, e)); go.setVisibility(View.VISIBLE); go.setEnabled(true); go.setText("Try again"); });
                    return;
                }
            }
            if (polling) main.post(() -> { msg.setTextColor(Ui.DANGER); msg.setText("The code ran out. Tap Try again for a new one."); go.setVisibility(View.VISIBLE); go.setEnabled(true); go.setText("Try again"); });
            polling = false;
        }).start();
    }

    private void copy(String s) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Glass Mail", s));
    }
}
