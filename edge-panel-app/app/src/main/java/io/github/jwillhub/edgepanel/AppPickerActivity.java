package io.github.jwillhub.edgepanel;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Pick the apps for the panel. Tap order is the order they show in. */
public class AppPickerActivity extends Activity {
    private static final class App { String pkg; CharSequence name; Drawable icon; View row; TextView mark; }
    private final List<App> all = new ArrayList<>();
    private List<String> picked;
    private LinearLayout list;
    private TextView count;
    private int accent;

    private int dp(float v) { return Ui.dp(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        accent = Prefs.color(this);
        picked = new ArrayList<>(Prefs.apps(this));
        getWindow().setDecorFitsSystemWindows(false);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            v.setPadding(dp(18), i.top + dp(20), dp(18), i.bottom + dp(14));
            return in;
        });
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.text(this, "Your apps", 30, 300, Ui.INK), new LinearLayout.LayoutParams(0, -2, 1));
        TextView done = Ui.pill(this, "Done", true, accent);
        done.setOnClickListener(v -> finish());
        top.addView(done);
        page.addView(top);
        count = Ui.text(this, "", 13, 400, Ui.MUTED);
        page.addView(count, gap(6));

        EditText search = new EditText(this);
        search.setHint("Search apps");
        search.setHintTextColor(Ui.MUTED);
        search.setTextColor(Ui.INK);
        search.setTypeface(Ui.font(this, 400));
        search.setSingleLine(true);
        search.setPadding(dp(16), dp(12), dp(16), dp(12));
        search.setBackground(Ui.round(0x1AFFFFFF, dp(16), 0x33FFFFFF, dp(1)));
        page.addView(search, gap(14));

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1); sl.topMargin = dp(10);
        page.addView(sv, sl);
        setContentView(page);

        TextView loading = Ui.text(this, "Loading your apps\u2026", 14, 400, Ui.MUTED);
        list.addView(loading, gap(12));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) {
                String q = e.toString().trim().toLowerCase(Locale.ROOT);
                for (App a : all) a.row.setVisibility(q.isEmpty() || a.name.toString().toLowerCase(Locale.ROOT).contains(q) ? View.VISIBLE : View.GONE);
            }
        });

        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            Set<String> seen = new HashSet<>();
            List<App> found = new ArrayList<>();
            for (ResolveInfo r : pm.queryIntentActivities(main, 0)) {
                String pkg = r.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                App a = new App(); a.pkg = pkg; a.name = r.loadLabel(pm); a.icon = r.loadIcon(pm);
                found.add(a);
            }
            found.sort((x, y) -> x.name.toString().compareToIgnoreCase(y.name.toString()));
            runOnUiThread(() -> { list.removeAllViews(); for (App a : found) add(a); all.addAll(found); marks(); });
        }).start();
    }

    private void add(App a) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(10), dp(4), dp(10));
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(a.icon);
        row.addView(iv, new LinearLayout.LayoutParams(dp(42), dp(42)));
        TextView n = Ui.text(this, a.name, 15, 400, Ui.INK);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1); nl.leftMargin = dp(14);
        row.addView(n, nl);
        TextView mark = Ui.text(this, "", 13, 600, 0xFF07080C);
        mark.setGravity(Gravity.CENTER);
        row.addView(mark, new LinearLayout.LayoutParams(dp(28), dp(28)));
        row.setOnClickListener(v -> {
            if (!picked.remove(a.pkg)) picked.add(a.pkg);
            Prefs.setApps(this, picked);
            EdgeService.send(this, EdgeService.RELOAD);
            marks();
        });
        a.row = row; a.mark = mark;
        list.addView(row);
    }

    private void marks() {
        for (App a : all) {
            int i = picked.indexOf(a.pkg);
            GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
            if (i >= 0) g.setColor(accent); else g.setStroke(dp(1.5f), 0x55FFFFFF);
            a.mark.setBackground(g);
            a.mark.setText(i >= 0 ? String.valueOf(i + 1) : "");
            a.row.setContentDescription(a.name + (i >= 0 ? ", picked " + (i + 1) : ", not picked"));
        }
        count.setText(picked.isEmpty() ? "Tap the apps you want in the panel. They show in the order you tap them."
                : picked.size() + " picked. Tap again to take one out. Six fit on the first screen of the panel.");
    }

    private LinearLayout.LayoutParams gap(int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(top);
        return l;
    }
}
