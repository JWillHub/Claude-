package io.github.jwillhub.edgepanel;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.function.IntConsumer;

/** The settings page: setup steps, the handle, and what goes in the panel. */
public class MainActivity extends Activity {
    private static final int PICK = 7, ASK_NOTE = 8, ASK_CALL = 9;
    private ScrollView sv;
    private LinearLayout col;
    private View shotCard;
    private int accent;
    private String show;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars());
            col.setPadding(dp(18), i.top + dp(24), dp(18), i.bottom + dp(32));
            return in;
        });
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(48), dp(18), dp(32));
        sv.addView(col, new FrameLayout.LayoutParams(-1, -2));
        setContentView(sv);
        getWindow().setDecorFitsSystemWindows(false);
        show = getIntent().getStringExtra("show");
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); show = i.getStringExtra("show"); }

    @Override protected void onResume() {
        super.onResume();
        if (Settings.canDrawOverlays(this)) EdgeService.start(this);
        int y = sv.getScrollY();
        render();
        if ("add".equals(show)) { show = null; pickContact(); }
        else if ("shot".equals(show) && shotCard != null) { show = null; sv.post(() -> sv.smoothScrollTo(0, shotCard.getTop() - dp(20))); }
        else sv.post(() -> sv.scrollTo(0, y));
    }

    private int dp(float v) { return Ui.dp(this, v); }

    private void render() {
        accent = Prefs.color(this);
        col.removeAllViews();
        TextView h = Ui.text(this, "Glass Edge", 38, 300, Ui.INK);
        h.setLetterSpacing(-0.02f);
        col.addView(h);
        TextView sub = Ui.text(this, "A glowing line on the edge of your screen. Swipe in from it for your apps, people and quick tools. Tap outside the panel to close it.", 15, 400, 0xFFAAB2C4);
        col.addView(sub, gap(10));

        boolean overlay = Settings.canDrawOverlays(this);
        boolean notes = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        boolean battery = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());

        // ---- setup ----
        LinearLayout setup = card(overlay && notes && battery ? "All set" : "Get it ready");
        setup.addView(step("1", "Show over other apps", overlay ? "Done." : "Needed. Tap, find Glass Edge in the list if asked, and switch it on. Then come back here.", overlay,
                () -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())))));
        setup.addView(step("2", "Allow notifications", notes ? "Done. You can hide the Glass Edge notification in Settings, the handle keeps working." : "Lets the handle keep running in the background.", notes,
                () -> {
                    if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) || !Prefs.p(this).getBoolean("askedNote", false)) {
                        Prefs.put(this, "askedNote", true);
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, ASK_NOTE);
                    } else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                }), gap(14));
        setup.addView(step("3", "Keep it running", battery ? "Done. Battery saving won’t close it." : "Tap, then Allow, so Samsung’s battery saving doesn’t close the handle.", battery,
                () -> {
                    try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); }
                    catch (Exception e) { appInfo(); }
                }), gap(14));

        // ---- on / off ----
        LinearLayout main = card(null);
        main.addView(toggle("Edge panel", overlay ? (Prefs.on(this) ? "The handle is on your screen." : "Off. The handle is hidden.") : "Finish step 1 first.",
                Prefs.on(this), on -> {
                    Prefs.put(this, "on", on);
                    if (on) EdgeService.start(this); else EdgeService.stop(this);
                    render();
                }));
        TextView open = Ui.pill(this, "Open the panel now", true, accent);
        open.setOnClickListener(v -> { if (overlay) { EdgeService.send(this, EdgeService.OPEN); moveTaskToBack(true); } });
        open.setAlpha(overlay ? 1f : 0.4f);
        main.addView(open, gap(16));

        // ---- handle ----
        LinearLayout hc = card("Handle");
        LinearLayout side = new LinearLayout(this);
        boolean right = Prefs.right(this);
        side.addView(choice("Left", !right, () -> { Prefs.put(this, "right", false); changed(); render(); }), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -2, 1); rl.leftMargin = dp(8);
        side.addView(choice("Right", right, () -> { Prefs.put(this, "right", true); changed(); render(); }), rl);
        hc.addView(side);
        hc.addView(slider("Position", "Higher", "Lower", 5, 95, Prefs.pos(this), v -> { Prefs.put(this, "pos", v); changed(); }), gap(18));
        hc.addView(slider("Length", "Shorter", "Longer", 60, 200, Prefs.len(this), v -> { Prefs.put(this, "len", v); changed(); }), gap(16));
        hc.addView(slider("Thickness", "Thinner", "Thicker", 2, 10, Prefs.thick(this), v -> { Prefs.put(this, "thick", v); changed(); }), gap(16));
        hc.addView(slider("Opacity", "Faint", "Bright", 20, 100, Prefs.opacity(this), v -> { Prefs.put(this, "opacity", v); changed(); }), gap(16));
        hc.addView(label("Color"), gap(18));
        LinearLayout colors = new LinearLayout(this);
        for (int i = 0; i < Prefs.COLORS.length; i++) {
            int color = Prefs.COLORS[i];
            View dot = new View(this);
            GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(color);
            if (color == accent) g.setStroke(dp(3), 0xFFFFFFFF); else g.setStroke(dp(1), 0x40FFFFFF);
            dot.setBackground(g);
            dot.setContentDescription(Prefs.COLOR_NAMES[i]);
            dot.setOnClickListener(v -> { Prefs.put(this, "color", color); changed(); render(); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(34), dp(34)); if (i > 0) l.leftMargin = dp(12);
            colors.addView(dot, l);
        }
        hc.addView(colors, gap(10));
        hc.addView(hint("Changes show on the real handle right away. If Samsung’s own Edge panel handle is on the same side, turn that one off in Settings, Display, Edge panels, or move this one."), gap(16));

        // ---- apps ----
        LinearLayout ac = card("Your apps");
        List<String> apps = Prefs.apps(this);
        PackageManager pm = getPackageManager();
        if (apps.isEmpty()) ac.addView(hint("No apps picked yet."));
        else {
            LinearLayout icons = new LinearLayout(this);
            icons.setGravity(Gravity.CENTER_VERTICAL);
            for (int i = 0; i < Math.min(apps.size(), 6); i++) {
                ImageView iv = new ImageView(this);
                try { iv.setImageDrawable(pm.getApplicationIcon(apps.get(i))); } catch (Exception ignored) { }
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(38), dp(38)); if (i > 0) l.leftMargin = dp(8);
                icons.addView(iv, l);
            }
            if (apps.size() > 6) icons.addView(Ui.text(this, "  +" + (apps.size() - 6), 14, 600, Ui.SOFT));
            ac.addView(icons);
        }
        TextView pick = Ui.pill(this, "Pick apps", false, accent);
        pick.setOnClickListener(v -> startActivity(new Intent(this, AppPickerActivity.class)));
        ac.addView(pick, gap(14));

        // ---- people ----
        LinearLayout pc = card("People");
        List<Prefs.Person> people = Prefs.people(this);
        if (people.isEmpty()) pc.addView(hint("Add the people you call or text the most. In the panel, tap a person to call, hold to text."));
        for (int i = 0; i < people.size(); i++) {
            final int n = i;
            Prefs.Person p = people.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout names = new LinearLayout(this); names.setOrientation(LinearLayout.VERTICAL);
            TextView nm = Ui.text(this, p.name, 15, 600, Ui.INK); nm.setSingleLine(true); nm.setEllipsize(TextUtils.TruncateAt.END);
            names.addView(nm);
            names.addView(Ui.text(this, p.number, 13, 400, Ui.MUTED), gap(3));
            row.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
            TextView up = Ui.text(this, "Up", 13, 600, n == 0 ? 0x40FFFFFF : Ui.SOFT);
            up.setPadding(dp(10), dp(8), dp(10), dp(8));
            up.setOnClickListener(v -> { if (n > 0) { List<Prefs.Person> l = Prefs.people(this); l.add(n - 1, l.remove(n)); Prefs.setPeople(this, l); changed(); render(); } });
            row.addView(up);
            TextView rm = Ui.text(this, "Remove", 13, 600, 0xFFFF9AA8);
            rm.setPadding(dp(10), dp(8), 0, dp(8));
            rm.setOnClickListener(v -> {
                List<Prefs.Person> l = Prefs.people(this); Prefs.Person gone = l.remove(n);
                if (gone.photo != null) new File(gone.photo).delete();
                Prefs.setPeople(this, l); changed(); render();
            });
            row.addView(rm);
            pc.addView(row, gap(i == 0 ? 0 : 10));
        }
        TextView addP = Ui.pill(this, "Add a person", false, accent);
        addP.setOnClickListener(v -> pickContact());
        pc.addView(addP, gap(14));

        // ---- tools ----
        LinearLayout tc = card("Quick tools");
        tc.addView(hint("The first four that are on also show on the Apps page of the panel."));
        List<String> tools = Prefs.tools(this);
        for (int i = 0; i < Prefs.TOOLS.length; i++) {
            String t = Prefs.TOOLS[i];
            tc.addView(toggle(Prefs.TOOL_NAMES[i], null, tools.contains(t), on -> { Prefs.setTool(this, t, on); changed(); }), gap(i == 0 ? 12 : 6));
        }

        // ---- screenshot ----
        boolean shotOn = shotEnabled();
        LinearLayout sc = card("Screenshot button");
        shotCard = sc;
        sc.addView(hint(shotOn ? "On. The Screenshot tool in the panel takes a screenshot for you."
                : "Optional. Android only lets an app take a screenshot through its accessibility setting, so the Screenshot tool needs this one switch. It does nothing else and reads nothing on your screen."));
        if (!shotOn) {
            sc.addView(bodyText("1. Tap Turn on. Open Installed apps (or Downloaded apps), tap Glass Edge screenshot button, and switch it on."), gap(12));
            sc.addView(bodyText("2. If it says Restricted setting, tap App info below, then the three dots at the top right, then Allow restricted settings. Then do step 1 again."), gap(8));
            LinearLayout b2 = new LinearLayout(this);
            TextView on = Ui.pill(this, "Turn on", true, accent);
            on.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            b2.addView(on, new LinearLayout.LayoutParams(0, -2, 1));
            TextView info = Ui.pill(this, "App info", false, accent);
            info.setOnClickListener(v -> appInfo());
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(0, -2, 1); il.leftMargin = dp(8);
            b2.addView(info, il);
            sc.addView(b2, gap(14));
        }

        // ---- calls ----
        boolean call = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        LinearLayout cc = card("One-tap calling");
        cc.addView(hint(call ? "On. Tapping a person calls them right away." : "Optional. Without it, tapping a person opens the phone app with their number ready, and you tap call."));
        if (!call) {
            TextView ask = Ui.pill(this, "Allow calls", false, accent);
            ask.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, ASK_CALL));
            cc.addView(ask, gap(14));
        }

        // ---- boot ----
        LinearLayout bc = card(null);
        bc.addView(toggle("Start when the phone turns on", null, Prefs.boot(this), on -> Prefs.put(this, "boot", on)));

        TextView foot = hint("Glass Edge has no internet access. Your apps and people stay on this phone. Font: Manrope, SIL Open Font License.");
        col.addView(foot, gap(22));
    }

    private void changed() { EdgeService.send(this, EdgeService.RELOAD); }

    private boolean shotEnabled() {
        if (ShotService.self != null) return true;
        String on = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return on != null && on.contains(getPackageName() + "/") && on.contains("ShotService");
    }

    private void appInfo() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
    }

    // ---- contacts ----
    private void pickContact() {
        try { startActivityForResult(new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), PICK); }
        catch (Exception e) { Tools.toast(this, "No contacts app found."); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        String[] cols = {ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI};
        try (Cursor cur = getContentResolver().query(data.getData(), cols, null, null, null)) {
            if (cur == null || !cur.moveToFirst()) return;
            Prefs.Person p = new Prefs.Person();
            p.name = cur.getString(0); p.number = cur.getString(1);
            if (p.name == null || p.name.isEmpty()) p.name = p.number;
            String photo = cur.getString(2);
            if (photo != null) {
                File f = new File(getFilesDir(), "person_" + System.currentTimeMillis() + ".jpg");
                try (InputStream in = getContentResolver().openInputStream(Uri.parse(photo)); OutputStream out = new FileOutputStream(f)) {
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    p.photo = f.getAbsolutePath();
                } catch (Exception e) { f.delete(); }
            }
            List<Prefs.Person> l = Prefs.people(this);
            l.add(p);
            Prefs.setPeople(this, l);
            changed();
        } catch (Exception e) { Tools.toast(this, "Couldn’t read that contact."); }
    }

    @Override public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        super.onRequestPermissionsResult(req, p, r);
        render();
    }

    // ---- building blocks ----
    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(18), dp(18), dp(18));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x24FFFFFF, 0x0DFFFFFF});
        g.setCornerRadius(dp(26)); g.setStroke(dp(1), 0x33FFFFFF);
        c.setBackground(g);
        if (title != null) {
            TextView t = Ui.text(this, title, 20, 300, Ui.INK);
            c.addView(t);
            LinearLayout inner = new LinearLayout(this);
            inner.setOrientation(LinearLayout.VERTICAL);
            c.addView(inner, gap(14));
            col.addView(c, gap(18));
            return inner;
        }
        col.addView(c, gap(18));
        return c;
    }

    private View step(String n, String title, String sub, boolean done, Runnable go) {
        LinearLayout row = new LinearLayout(this);
        TextView num = Ui.text(this, done ? "\u2713" : n, 14, 600, done ? 0xFF07080C : Ui.INK);
        num.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
        if (done) g.setColor(accent); else { g.setColor(0x1AFFFFFF); g.setStroke(dp(1), 0x40FFFFFF); }
        num.setBackground(g);
        row.addView(num, new LinearLayout.LayoutParams(dp(30), dp(30)));
        LinearLayout txt = new LinearLayout(this); txt.setOrientation(LinearLayout.VERTICAL);
        txt.addView(Ui.text(this, title, 15, 600, Ui.INK));
        txt.addView(Ui.text(this, sub, 13, 400, Ui.MUTED), gap(4));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1); tl.leftMargin = dp(12);
        row.addView(txt, tl);
        if (!done) {
            TextView b = Ui.pill(this, "Open", true, accent);
            b.setOnClickListener(v -> go.run());
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2); bl.leftMargin = dp(10); bl.gravity = Gravity.CENTER_VERTICAL;
            row.addView(b, bl);
        }
        return row;
    }

    private interface Bool { void set(boolean b); }

    private View toggle(String title, String sub, boolean on, Bool set) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout txt = new LinearLayout(this); txt.setOrientation(LinearLayout.VERTICAL);
        txt.addView(Ui.text(this, title, 15, 600, Ui.INK));
        if (sub != null) txt.addView(Ui.text(this, sub, 13, 400, Ui.MUTED), gap(4));
        row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(this);
        sw.setChecked(on);
        int[][] st = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(st, new int[]{0xFFFFFFFF, 0xFFB9C1D2}));
        sw.setTrackTintList(new ColorStateList(st, new int[]{accent, 0x55FFFFFF}));
        sw.setOnCheckedChangeListener((b, v) -> set.set(v));
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    private View choice(String s, boolean on, Runnable go) {
        TextView t = Ui.pill(this, s, on, accent);
        t.setOnClickListener(v -> go.run());
        return t;
    }

    private View slider(String title, String low, String high, int min, int max, int value, IntConsumer set) {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.addView(Ui.text(this, title, 15, 600, Ui.INK), new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(Ui.text(this, low + "  \u2013  " + high, 12, 400, Ui.MUTED));
        box.addView(top);
        SeekBar sb = new SeekBar(this);
        sb.setMin(min); sb.setMax(max); sb.setProgress(value);
        sb.setProgressTintList(ColorStateList.valueOf(accent));
        sb.setThumbTintList(ColorStateList.valueOf(0xFFFFFFFF));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(0x55FFFFFF));
        sb.setContentDescription(title);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { if (user) set.accept(v); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(sb, gap(6));
        return box;
    }

    private TextView label(String s) { return Ui.text(this, s, 13, 600, Ui.MUTED); }
    private TextView hint(String s) { return Ui.text(this, s, 13, 400, Ui.MUTED); }
    private TextView bodyText(String s) { return Ui.text(this, s, 14, 400, Ui.LABEL); }

    private LinearLayout.LayoutParams gap(int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(top);
        return l;
    }
}
