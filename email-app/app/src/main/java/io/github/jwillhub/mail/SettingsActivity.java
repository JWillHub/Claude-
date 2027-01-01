package io.github.jwillhub.mail;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Each profile (sign out or set up), new-mail notes, and the Outlook app ID. */
public class SettingsActivity extends Activity {
    private LinearLayout col;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.edgeToEdge(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.BLACK);
        Ui.insets(sv);
        col = Ui.column(this);
        col.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 30));
        sv.addView(col);
        setContentView(sv);
    }

    @Override protected void onResume() { super.onResume(); draw(); }

    private void draw() {
        Context c = this;
        col.removeAllViews();
        LinearLayout top = Ui.row(c);
        View back = Ui.iconButton(c, Icon.Kind.BACK, 44);
        back.setContentDescription("Back");
        back.setOnClickListener(v -> finish());
        top.addView(back);
        TextView t = Ui.text(c, "Settings", 22, Ui.INK, 800);
        LinearLayout.LayoutParams tp = Ui.lpw(1);
        tp.leftMargin = Ui.dp(c, 14);
        top.addView(t, tp);
        col.addView(top, Ui.margins(c, Ui.lp(-1, -2), 0, 0, 0, 18));

        for (String id : Account.IDS) {
            Account a = Account.load(this, id);
            LinearLayout card = card();
            card.addView(Ui.text(c, Account.label(id), 17, Ui.INK, 800));
            card.addView(Ui.line(c, a == null ? "Not set up" : a.email, 14, Ui.DIM, 500), Ui.margins(c, Ui.lp(-1, -2), 0, 4, 0, 12));
            TextView btn = Ui.button(c, a == null ? "Set up " + Account.label(id) : "Sign out", a == null);
            btn.setOnClickListener(v -> {
                if (a == null) startActivity(new Intent(this, SetupActivity.class).putExtra(SetupActivity.EXTRA_PROFILE, id));
                else Ui.confirm(this, "Sign out of " + Account.label(id) + "?", "Your mail stays in your account. This phone forgets the sign-in, and you can add it again any time.", "Sign out", () -> {
                    Mail.drop(id);
                    if (a.oauth) Ms.forget();
                    Account.remove(this, id);
                    draw();
                });
            });
            card.addView(btn, Ui.lp(-1, -2));
        }

        LinearLayout n = card();
        LinearLayout r = Ui.row(c);
        LinearLayout words = Ui.column(c);
        words.addView(Ui.text(c, "New mail notes", 17, Ui.INK, 800));
        words.addView(Ui.text(c, "Checks about every 15 minutes and lets you know about new unread mail.", 14, Ui.DIM, 500), Ui.margins(c, Ui.lp(-1, -2), 0, 4, 0, 0));
        r.addView(words, Ui.lpw(1));
        Switch s = new Switch(c);
        s.setChecked(App.notify(this));
        s.setContentDescription("New mail notes");
        s.setOnCheckedChangeListener((v, on) -> App.setNotify(this, on));
        r.addView(s);
        n.addView(r);

        String ms = App.outlookClientId(this);
        if (!ms.isEmpty()) {
            LinearLayout o = card();
            o.addView(Ui.text(c, "Outlook app ID", 17, Ui.INK, 800));
            o.addView(Ui.line(c, ms, 13, Ui.DIM, 500), Ui.margins(c, Ui.lp(-1, -2), 0, 4, 0, 12));
            TextView clear = Ui.button(c, "Change app ID", false);
            clear.setOnClickListener(v -> Ui.confirm(this, "Change the app ID?", "You'll paste a new one when you set up Outlook. This also signs you out of Outlook.", "Change", () -> {
                Mail.drop(Account.OUTLOOK); Ms.forget(); Account.remove(this, Account.OUTLOOK); App.setOutlookClientId(this, ""); draw();
            }));
            o.addView(clear, Ui.lp(-1, -2));
        }

        String v = "";
        try { v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        TextView about = Ui.text(c, "Glass Mail " + v + "\nYour sign-ins are kept encrypted on this phone only.", 13, Ui.FAINT, 500);
        col.addView(about, Ui.margins(c, Ui.lp(-1, -2), 4, 10, 4, 0));
    }

    private LinearLayout card() {
        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.glass(this, 24));
        card.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16));
        col.addView(card, Ui.margins(this, Ui.lp(-1, -2), 0, 0, 0, 12));
        return card;
    }
}
