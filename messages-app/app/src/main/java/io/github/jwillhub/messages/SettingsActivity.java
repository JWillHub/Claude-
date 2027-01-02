package io.github.jwillhub.messages;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/** Settings: a short list of sections, each opening its own page (colors, chats, notifications, backup, texting app, about). */
public final class SettingsActivity extends Base {
    private LinearLayout preview;
    static final String[] PAGES = {"colors", "chats", "notes", "backup", "app", "about"};
    static final String[] PAGE_NAMES = {"Colors", "Chats", "Notifications", "Backup", "Texting app", "About"};
    private String page;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        page = getIntent().getStringExtra("page");
        if (page == null) page = "";
        int pi = java.util.Arrays.asList(PAGES).indexOf(page);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        Ui.fullScreen(col, t);

        LinearLayout bar = Ui.bar(this, t);
        ImageView back = Ui.barIcon(this, "back", t.accentOnInk(), "Back");
        bar.addView(back);
        back.setOnClickListener(v -> finish());
        TextView title = Ui.title(this, pi >= 0 ? PAGE_NAMES[pi] : "Settings", 26, t.accentOnInk());
        title.setPadding(Ui.dp(this, 4), 0, 0, 0);
        bar.addView(title, Ui.weight());
        LinearLayout box = Ui.joinedBox(this, t);
        col.addView(box, new LinearLayout.LayoutParams(-1, 0, 1f));
        box.addView(bar);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 24));
        sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        switch (page) {
            case "colors": {
                // live preview
                preview = new LinearLayout(this);
                preview.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams pvl = new LinearLayout.LayoutParams(-1, -2); pvl.topMargin = Ui.dp(this, 12);
                body.addView(preview, pvl);
                drawPreview(preview, t);


                HorizontalScrollView hs = new HorizontalScrollView(this);
                hs.setHorizontalScrollBarEnabled(false);
                hs.setClipToPadding(false);
                LinearLayout presets = new LinearLayout(this);
                presets.setPadding(0, Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 6));
                hs.addView(presets);
                body.addView(hs);
                int current = t.presetIndex();
                for (int i = 0; i < Theme.PRESETS.length; i++) {
                    final int k = i;
                    View card = presetCard(Theme.PRESETS[i], Theme.PRESET_NAMES[i], i == current);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 118), -2); lp.rightMargin = Ui.dp(this, 10);
                    presets.addView(card, lp);
                    card.setOnClickListener(v -> { Theme n = t.copy(); n.apply(Theme.PRESETS[k]); commit(n); });
                }
                if (current > 2) hs.post(() -> hs.scrollTo(Ui.dp(this, 128) * (current - 1), 0));

                LinearLayout colors = card(body);
                for (int i = 0; i < Theme.KEYS.length; i++) {
                    final int k = i;
                    LinearLayout row = row(colors, Theme.NAMES[i], null);
                    View sw = new View(this);
                    sw.setBackground(Ui.ring(t.get(i), Ui.dp(this, 19), Ui.withAlpha(t.textOn(t.theirs), 0x33), Ui.dp(this, 1)));
                    row.addView(sw, 0, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
                    ((LinearLayout.LayoutParams) row.getChildAt(1).getLayoutParams()).leftMargin = Ui.dp(this, 14);
                    TextView hex = Ui.text(this, Theme.hex(t.get(i)), 13, Ui.withAlpha(t.textOn(t.theirs), 0xB3));
                    row.addView(hex);
                    row.setOnClickListener(v -> pick(k));
                    divider(colors, i < Theme.KEYS.length - 1);
                }
                LinearLayout motion = card(body);
                toggle(motion, "Moving background", null, "specks", true, false);
                Widgets.Toggle mt = (Widgets.Toggle) ((LinearLayout) motion.getChildAt(0)).getChildAt(1);
                mt.changed = () -> { Prefs.get(this).edit().putBoolean("specks", mt.on).apply(); themeVersion++; recreate(); };

                break;
            }
            case "chats": {
                LinearLayout chats = card(body);
                LinearLayout size = row(chats, "Text size", null);
                String[] sizes = {"S", "M", "L"};
                for (int i = 0; i < 3; i++) {
                    final int k = i;
                    boolean on = Prefs.size(this) == i;
                    TextView s = Ui.title(this, sizes[i], 18, t.textOn(on ? t.accent : t.theirs));
                    s.setGravity(Gravity.CENTER);
                    s.setBackground(Ui.press(Ui.box(on ? t.accent : Ui.soft(t), Ui.dp(this, 19), 0, 0), t.ink));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)); lp.leftMargin = Ui.dp(this, 6);
                    size.addView(s, lp);
                    s.setContentDescription("Text size " + new String[]{"small", "medium", "large"}[i]);
                    s.setOnClickListener(v -> { Prefs.get(this).edit().putInt("size", k).apply(); themeVersion++; recreate(); });
                }
                int fi = java.util.Arrays.asList(Ui.FONTS).indexOf(Ui.font(this));
                LinearLayout fontRow = row(chats, "Font", Ui.FONT_NAMES[Math.max(0, fi)]);
                fontRow.setOnClickListener(v -> pickFont());
                divider(chats, true);
                toggle(chats, "Picture circles in the chat list", null, "circles", true, true);
                toggle(chats, "Corner on every bubble", null, "tails", true, true);
                toggle(chats, "Names in group chats", null, "group_names", true, true);
                toggle(chats, "Enter key sends", null, "enter_sends", false, true);
                toggle(chats, "Send reactions as texts", null, "send_reactions", true, true);
                toggle(chats, "Quick replies above the typing bar", null, "show_quick", true, true);
                LinearLayout qr = row(chats, "Edit quick replies", Extras.quick(this).size() + " saved");
                qr.setOnClickListener(v -> editQuick());
                divider(chats, true);
                String[] walls = {"Plain", "Dots", "My photo"};
                LinearLayout wall = row(chats, "Chat background", walls[Extras.wallKind(this)] + (Extras.wallKind(this) == 2 ? ", dimmed " + Extras.wallDim(this) + "%" : ""));
                wall.setOnClickListener(v -> pickWall());

                break;
            }
            case "backup": {
                LinearLayout bk = card(body);
                LinearLayout save = row(bk, "Save a backup", null);
                save.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json").putExtra(Intent.EXTRA_TITLE, "Messages texts " + new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date()) + ".json"), 21));
                divider(bk, true);
                LinearLayout load = row(bk, "Restore from a backup", null);
                load.setOnClickListener(v -> {
                    if (!isDefault(this)) { android.widget.Toast.makeText(this, "Make Messages your texting app first", android.widget.Toast.LENGTH_LONG).show(); return; }
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 22);
                });

                break;
            }
            case "notes": {
                LinearLayout notes = card(body);
                toggle(notes, "Notify me about new texts", null, "notify", true, true);
                toggle(notes, "Show the words in notifications", null, "preview", true, true);
                LinearLayout sound = row(notes, "Sound and vibration", null);
                sound.setOnClickListener(v -> {
                    Notify.channel(this);
                    startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                            .putExtra(Settings.EXTRA_CHANNEL_ID, Notify.CHANNEL));
                });

                break;
            }
            case "app": {
                LinearLayout app = card(body);
                boolean def = isDefault(this);
                LinearLayout st = row(app, def ? "Messages is your texting app" : "Make Messages your texting app", null);
                st.setOnClickListener(v -> {
                    if (!def) { android.app.role.RoleManager rm = getSystemService(android.app.role.RoleManager.class); startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_SMS), 7); }
                    else startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
                });
                divider(app, true);
                LinearLayout blocked = row(app, "Blocked numbers", null);
                blocked.setOnClickListener(v -> {
                    try { startActivity(getSystemService(TelecomManager.class).createManageBlockedNumbersIntent()); } catch (Exception ignored) { }
                });
                divider(app, true);
                LinearLayout info = row(app, "App info", null);
                info.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))));

                break;
            }
            case "about": {
                String ver = "";
                try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
                TextView about = Ui.text(this, "Messages " + ver + "\n\nFonts: Sora, Comic Neue, Patrick Hand, Atkinson Hyperlegible (SIL Open Font License). Picture message code from the Android Open Source Project through android-smsmms (Apache 2.0).", 12, Ui.withAlpha(t.onBg(), 0x8C));
                about.setTypeface(Ui.comicRegular(this));
                about.setPadding(Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6), 0);
                body.addView(about);
                break;
            }
            default: {
                LinearLayout menu = card(body);
                int cur = t.presetIndex();
                for (int i = 0; i < PAGES.length; i++) {
                    final String key = PAGES[i];
                    LinearLayout r = row(menu, PAGE_NAMES[i], key.equals("colors") ? (cur >= 0 ? Theme.PRESET_NAMES[cur] : "Your own") : null);
                    ImageView go = new ImageView(this);
                    go.setImageDrawable(new Icon("next", Ui.withAlpha(t.onPanel(), 0x8C), Ui.dp(this, 1.8f)));
                    LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)); gl.leftMargin = Ui.dp(this, 10);
                    r.addView(go, gl);
                    r.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class).putExtra("page", key)));
                    divider(menu, i < PAGES.length - 1);
                }
            }
        }

        setContentView(col);
    }

    @Override protected void onActivityResult(int r, int res, Intent d) {
        super.onActivityResult(r, res, d);
        if ((r == 21 || r == 22) && res == RESULT_OK && d != null && d.getData() != null) {
            Uri u = d.getData();
            android.widget.Toast.makeText(this, r == 21 ? "Saving your texts..." : "Putting your texts back...", android.widget.Toast.LENGTH_SHORT).show();
            bg(() -> {
                Backup.Result out = r == 21 ? Backup.save(this, u) : Backup.restore(this, u);
                ui(() -> {
                    String msg = out.error != null ? "That didn't work: " + out.error
                            : r == 21 ? "Saved " + out.sms + " texts and " + out.mms + " picture or group texts."
                            : "Put back " + out.sms + " texts and " + out.mms + " picture or group texts." + (out.skipped > 0 ? " " + out.skipped + " were already here." : "");
                    Ui.sheet(this, t, r == 21 ? "Backup" : "Restore", Ui.text(this, msg, 16, t.textOn(t.theirs))).show();
                });
            });
            return;
        }
        if (r == 23 && res == RESULT_OK && d != null && d.getData() != null) {
            Uri u = d.getData();
            bg(() -> {
                try (java.io.InputStream is = getContentResolver().openInputStream(u); java.io.FileOutputStream os = new java.io.FileOutputStream(Wallpaper.file(this))) {
                    byte[] buf = new byte[65536]; int n; while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
                    Prefs.get(this).edit().putInt("wall", 2).apply();
                } catch (Exception ignored) { }
                ui(() -> { themeVersion++; recreate(); });
            });
            return;
        }
        recreate();
    }

    private void editQuick() {
        java.util.List<String> q = new java.util.ArrayList<>(Extras.quick(this));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int fg = t.textOn(t.theirs);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            rows.removeAllViews();
            for (String s : q) {
                LinearLayout r = new LinearLayout(this);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setMinimumHeight(Ui.dp(this, 60));
                TextView tv = Ui.text(this, s, 16, fg);
                tv.setPadding(0, Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
                r.addView(tv, Ui.weight());
                ImageView x = Ui.iconButton(this, "close", Ui.soft(t), 0, fg, 40, "Remove " + s);
                r.addView(x, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
                x.setOnClickListener(v -> { q.remove(s); Extras.setQuick(this, q); draw[0].run(); });
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2); rl.bottomMargin = Ui.dp(this, 8);
                rows.addView(r, rl);
            }
        };
        draw[0].run();
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(rows);
        body.addView(sv, new LinearLayout.LayoutParams(-1, Ui.dp(this, 300)));
        LinearLayout add = new LinearLayout(this);
        add.setGravity(Gravity.CENTER_VERTICAL);
        add.setPadding(0, Ui.dp(this, 14), 0, 0);
        EditText e = new EditText(this);
        e.setHint("Add a quick reply"); e.setTypeface(Ui.comic(this)); e.setTextSize(16);
        e.setTextColor(fg); e.setHintTextColor(Ui.withAlpha(fg, 0x8C)); e.setSingleLine(true);
        e.setBackground(Ui.box(Ui.soft(t), Ui.dp(this, 24), 0, 0));
        e.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        Ui.selection(e, t, t.theirs);
        add.addView(e, Ui.weight());
        ImageView plus = Ui.iconButton(this, "plus", t.accent, 0, t.textOn(t.accent), 48, "Add");
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)); pl.leftMargin = Ui.dp(this, 10);
        add.addView(plus, pl);
        plus.setOnClickListener(v -> {
            String s = e.getText().toString().trim();
            if (s.isEmpty() || q.contains(s)) return;
            q.add(s); Extras.setQuick(this, q); e.setText(""); draw[0].run();
        });
        body.addView(add);
        TextView done = Ui.pill(this, "Done", t.accent, t.ink, t);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2); dl.gravity = Gravity.END; dl.topMargin = Ui.dp(this, 12);
        body.addView(done, dl);
        Dialog d = Ui.sheet(this, t, "Quick replies", body);
        done.setOnClickListener(v -> d.dismiss());
        d.setOnDismissListener(x -> { themeVersion++; recreate(); });
        d.show();
    }

    private void pickWall() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int fg = t.textOn(t.theirs);
        String[] names = {"Plain", "Dots", "My photo"};
        Dialog[] d = new Dialog[1];
        for (int i = 0; i < 3; i++) {
            final int k = i;
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(this, 4), Ui.dp(this, 7), Ui.dp(this, 4), Ui.dp(this, 7));
            r.setBackground(Ui.press(new android.graphics.drawable.ColorDrawable(0), t.ink));
            View sw = new View(this);
            android.graphics.drawable.Drawable prev = i == 0 ? Ui.box(t.panel, 0, 0, 0) : i == 1 ? dotsPreview() : Ui.box(Ui.mix(t.panel, t.ink, 0.3f), 0, 0, 0);
            sw.setBackground(prev);
            Ui.clipRound(sw, Ui.dp(this, 10));
            if (Extras.wallKind(this) == i) sw.setForeground(Ui.ring(0, Ui.dp(this, 10), t.accent, Ui.dp(this, 2.5f)));
            r.addView(sw, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
            TextView n = Ui.text(this, names[i], 16, fg);
            r.setContentDescription(names[i] + (Extras.wallKind(this) == i ? ", in use" : ""));
            n.setPadding(Ui.dp(this, 14), 0, 0, 0);
            r.addView(n, Ui.weight());
            r.setOnClickListener(v -> {
                d[0].dismiss();
                if (k == 2) {
                    try { startActivityForResult(new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES), 23); }
                    catch (Exception e) { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 23); }
                } else { Prefs.get(this).edit().putInt("wall", k).apply(); themeVersion++; recreate(); }
            });
            body.addView(r);
        }
        if (Extras.wallKind(this) == 2) {
            TextView l = Ui.text(this, "Dim", 15, fg);
            l.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), 0, Ui.dp(this, 2));
            body.addView(l);
            Widgets.Slider dim = new Widgets.Slider(this, t.ink, t.theirs);
            dim.setColors(new int[]{Ui.mix(t.panel, 0xFFFFFFFF, 0.6f), t.panel});
            dim.value = Extras.wallDim(this) / 85f;
            dim.listener = (v, done) -> { if (done) Prefs.get(this).edit().putInt("wall_dim", Math.round(v * 85)).apply(); };
            body.addView(dim, new LinearLayout.LayoutParams(-1, -2));
        }
        d[0] = Ui.sheet(this, t, "Chat background", body);
        d[0].setOnDismissListener(x -> { themeVersion++; myVersion = themeVersion; });
        d[0].show();
    }

    private android.graphics.drawable.Drawable dotsPreview() {
        int old = Prefs.get(this).getInt("wall", 0);
        Prefs.get(this).edit().putInt("wall", 1).commit();
        Wallpaper w = new Wallpaper(this, t);
        Prefs.get(this).edit().putInt("wall", old).commit();
        return w;
    }

    private void commit(Theme n) {
        n.save(this);
        themeVersion++;
        recreate();
    }

    // ---------- pieces ----------

    private void section(LinearLayout body, String name) {
        TextView c = Ui.caption(this, name, t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Ui.dp(this, 26); lp.bottomMargin = Ui.dp(this, 10); lp.leftMargin = Ui.dp(this, 2);
        body.addView(c, lp);
    }

    private LinearLayout card(LinearLayout body) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.box(Ui.card(t), Ui.dp(this, 24), 0, 0));
        c.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = Ui.dp(this, 8);
        body.addView(c, lp);
        return c;
    }

    /** each font shown in its own letters, so the look is clear before picking */
    private void pickFont() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        android.app.Dialog[] d = new android.app.Dialog[1];
        String now = Ui.font(this);
        for (int i = 0; i < Ui.FONTS.length; i++) {
            String key = Ui.FONTS[i];
            boolean on = key.equals(now);
            LinearLayout opt = new LinearLayout(this);
            opt.setOrientation(LinearLayout.VERTICAL);
            opt.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 14));
            int optFill = on ? t.accent : Ui.soft(t);
            opt.setBackground(Ui.press(Ui.box(optFill, Ui.dp(this, 20), 0, 0), t.ink));
            int fg = t.textOn(optFill);
            TextView name = new TextView(this);
            name.setText(Ui.FONT_NAMES[i]);
            name.setTypeface(Ui.face(this, key, 2)); name.setTextSize(18); name.setTextColor(fg);
            opt.addView(name);
            TextView sample = new TextView(this);
            sample.setText("Can you grab milk on the way home? Thanks!");
            sample.setTypeface(Ui.face(this, key, 1)); sample.setTextSize(Prefs.textSp(this)); sample.setTextColor(fg);
            sample.setPadding(0, Ui.dp(this, 4), 0, 0);
            opt.addView(sample);
            opt.setContentDescription("Font " + Ui.FONT_NAMES[i] + (on ? ", in use" : ""));
            opt.setOnClickListener(v -> {
                Prefs.get(this).edit().putString("font", key).apply();
                if (d[0] != null) d[0].dismiss();
                themeVersion++; recreate();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = Ui.dp(this, 10);
            list.addView(opt, lp);
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(list);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout.LayoutParams svl = new LinearLayout.LayoutParams(-1, Math.min(Ui.dp(this, 520), Math.round(getResources().getDisplayMetrics().heightPixels * 0.62f)));
        sv.setLayoutParams(svl);
        d[0] = Ui.slideCard(this, t, "Font", sv);
        d[0].show();
    }

    private LinearLayout row(LinearLayout card, String name, String sub) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        r.setMinimumHeight(Ui.dp(this, 60));
        r.setBackground(Ui.press(new android.graphics.drawable.ColorDrawable(0), t.ink));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        int fg = t.onPanel();
        words.addView(Ui.text(this, name, 16, fg));
        r.addView(words, Ui.weight());
        if (sub != null) {
            TextView s = Ui.text(this, sub, 14, Ui.withAlpha(fg, 0x99));
            s.setTypeface(Ui.comicRegular(this));
            s.setSingleLine(true);
            s.setPadding(Ui.dp(this, 10), 0, 0, 0);
            r.addView(s);
        }
        card.addView(r);
        return r;
    }

    private void divider(LinearLayout card, boolean show) {
        if (!show) return;
        View d = new View(this);
        d.setBackgroundColor(Ui.withAlpha(t.onPanel(), 0x14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(this, 0.7f)));
        lp.leftMargin = Ui.dp(this, 12); lp.rightMargin = Ui.dp(this, 12);
        card.addView(d, lp);
    }

    private void toggle(LinearLayout card, String name, String sub, String key, boolean def, boolean line) {
        LinearLayout r = row(card, name, sub);
        Widgets.Toggle tg = new Widgets.Toggle(this, t, Prefs.get(this).getBoolean(key, def));
        tg.setContentDescription(name);
        r.addView(tg);
        tg.changed = () -> { Prefs.get(this).edit().putBoolean(key, tg.on).apply(); themeVersion++; myVersion = themeVersion; };
        r.setOnClickListener(v -> tg.performClick());
        if (line) divider(card, true);
    }

    private View presetCard(int[] p, String name, boolean on) {
        Theme pt = new Theme(); pt.apply(p);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        c.setBackground(Ui.press(Ui.ring(pt.bg, Ui.dp(this, 20), on ? pt.accent : Ui.withAlpha(t.onBg(), 0x26), Ui.dp(this, on ? 2.5f : 1)), t.ink));
        LinearLayout mini = new LinearLayout(this);
        mini.setOrientation(LinearLayout.VERTICAL);
        mini.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        mini.setBackground(Ui.box(pt.panel, Ui.dp(this, 14), 0, 0));
        mini.addView(miniBalloon(pt.theirs, pt.ink, true), new LinearLayout.LayoutParams(Ui.dp(this, 62), Ui.dp(this, 24)));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 24)); ml.gravity = Gravity.END; ml.topMargin = Ui.dp(this, 4);
        mini.addView(miniBalloon(pt.mine, pt.ink, false), ml);
        c.addView(mini, new LinearLayout.LayoutParams(-1, -2));
        TextView n = Ui.title(this, name, 14, pt.onBg());
        n.setPadding(0, Ui.dp(this, 8), 0, 0);
        n.setSingleLine(true);
        c.addView(n);
        c.setContentDescription(name + (on ? ", in use" : ""));
        return c;
    }

    private View miniBalloon(int fill, int ink, boolean left) {
        View v = new View(this);
        v.setBackground(new Balloon(fill, ink, 0, Ui.dp(this, 10), left ? Balloon.LEFT : Balloon.RIGHT, 0, 0, 0, 0, 0));
        return v;
    }

    /** a small chat so changes can be seen right away */
    private void drawPreview(LinearLayout box, Theme pt) {
        box.removeAllViews();
        box.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        box.setBackground(Ui.ring(pt.bg, Ui.dp(this, 28), Ui.withAlpha(t.onBg(), 0x1F), Ui.dp(this, 1)));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 8), 0);
        TextView face = Ui.avatar(this, "Nicole", 32, pt, Ui.personColor(pt, "5551234"));
        bar.addView(face);
        TextView who = Ui.text(this, "Nicole", 16, pt.onBg());
        who.setTypeface(Ui.medium(this));
        who.setPadding(Ui.dp(this, 10), 0, 0, 0);
        bar.addView(who, Ui.weight());
        ImageView ph = new ImageView(this);
        ph.setImageDrawable(new Icon("phone", pt.onBg(), Ui.dp(this, 1.8f)));
        bar.addView(ph, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        box.addView(bar);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 6));
        panel.setBackground(Ui.box(pt.panel, Ui.dp(this, 22), 0, 0));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, -2); pl.topMargin = Ui.dp(this, 8);
        box.addView(panel, pl);
        panel.addView(previewBalloon(pt, "Can you grab her from school today?", false));
        panel.addView(previewBalloon(pt, "Yep, leaving work at 3", true));
    }

    private View previewBalloon(Theme pt, String s, boolean mine) {
        int fill = mine ? pt.mine : pt.theirs;
        TextView tv = Ui.text(this, s, 15, pt.textOn(fill));
        tv.setBackground(new Balloon(fill, pt.ink, 0, Ui.dp(this, 18), mine ? Balloon.RIGHT : Balloon.LEFT, 0, 0, 0, Ui.dp(this, 14), Ui.dp(this, 9)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = mine ? Gravity.END : Gravity.START; lp.bottomMargin = Ui.dp(this, 6);
        if (mine) lp.leftMargin = Ui.dp(this, 40); else lp.rightMargin = Ui.dp(this, 40);
        tv.setLayoutParams(lp);
        return tv;
    }

    // ---------- color picker ----------

    private static final int[] SWATCHES = {
            0xFF000000, 0xFF0B1633, 0xFF062629, 0xFF130B26, 0xFF21150F, 0xFF0B1F17,
            0xFF1C2A57, 0xFF123E42, 0xFF2A1C4D, 0xFF3B2A20, 0xFF18392C, 0xFF1F1F22,
            0xFFA8C8FF, 0xFF86E3D2, 0xFFE6C8FF, 0xFFFFC48A, 0xFFB4F0A6, 0xFFFFFFFF,
            0xFFFFC2D6, 0xFFFF9F8A, 0xFFFFE08A, 0xFF7FB2FF, 0xFFEEF3FF, 0xFF9AA3B5};

    private void pick(int which) {
        Theme work = t.copy();
        int start = t.get(which);
        float[] hsv = new float[3];
        Color.colorToHSV(start, hsv);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int fg = t.textOn(t.theirs);

        LinearLayout pv = new LinearLayout(this);
        pv.setOrientation(LinearLayout.VERTICAL);
        body.addView(pv);
        drawPreview(pv, work);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        View swatch = new View(this);
        top.addView(swatch, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        EditText hex = new EditText(this);
        hex.setTypeface(Ui.comic(this)); hex.setTextSize(18); hex.setTextColor(fg);
        hex.setSingleLine(true);
        Ui.selection(hex, t, t.theirs);
        hex.setBackground(Ui.box(t.theirs, Ui.dp(this, 22), t.ink, Ui.dp(this, 3)));
        hex.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        LinearLayout.LayoutParams hl = Ui.weight(); hl.leftMargin = Ui.dp(this, 12);
        top.addView(hex, hl);
        body.addView(top);

        Widgets.Slider hue = new Widgets.Slider(this, t.ink, t.theirs), sat = new Widgets.Slider(this, t.ink, t.theirs), val = new Widgets.Slider(this, t.ink, t.theirs);
        hue.setColors(new int[]{0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000});
        String[] labels = {"Color", "Strength", "Lightness"};
        Widgets.Slider[] sliders = {hue, sat, val};
        for (int i = 0; i < 3; i++) {
            TextView l = Ui.title(this, labels[i], 14, fg);
            l.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), 0, 0);
            body.addView(l);
            body.addView(sliders[i], new LinearLayout.LayoutParams(-1, -2));
        }
        boolean[] typing = {false};
        Runnable redraw = () -> {
            int col = Color.HSVToColor(hsv);
            work.set(which, col);
            swatch.setBackground(Ui.box(col, Ui.dp(this, 24), t.ink, Ui.dp(this, 3)));
            hue.value = hsv[0] / 360f; sat.value = hsv[1]; val.value = hsv[2];
            sat.setColors(new int[]{Color.HSVToColor(new float[]{hsv[0], 0, hsv[2]}), Color.HSVToColor(new float[]{hsv[0], 1, hsv[2]})});
            val.setColors(new int[]{0xFF000000, Color.HSVToColor(new float[]{hsv[0], hsv[1], 1})});
            hue.invalidate();
            if (!typing[0]) { String h = Theme.hex(col); if (!h.equalsIgnoreCase(hex.getText().toString())) hex.setText(h); }
            drawPreview(pv, work);
        };
        hue.listener = (v, d) -> { hsv[0] = v * 360f; redraw.run(); };
        sat.listener = (v, d) -> { hsv[1] = v; redraw.run(); };
        val.listener = (v, d) -> { hsv[2] = v; redraw.run(); };
        hex.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) {
                String s = e.toString().trim();
                if (!s.startsWith("#")) s = "#" + s;
                if (s.length() == 7) {
                    try { Color.colorToHSV(Color.parseColor(s), hsv); typing[0] = true; redraw.run(); typing[0] = false; } catch (Exception ignored) { }
                }
            }
        });

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(6);
        grid.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        int cell = (Math.min(getResources().getDisplayMetrics().widthPixels, Ui.dp(this, 480)) - Ui.dp(this, 110)) / 6;
        for (int sc : SWATCHES) {
            View s = new View(this);
            s.setBackground(Ui.press(Ui.box(sc, cell / 2f, t.ink, Ui.dp(this, 2.5f)), t.ink));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell - Ui.dp(this, 8); lp.height = cell - Ui.dp(this, 8);
            lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            grid.addView(s, lp);
            s.setContentDescription(Theme.hex(sc));
            s.setOnClickListener(v -> { Color.colorToHSV(sc, hsv); redraw.run(); });
        }
        body.addView(grid);

        LinearLayout btns = new LinearLayout(this);
        btns.setGravity(Gravity.END);
        btns.setPadding(0, Ui.dp(this, 10), 0, 0);
        TextView no = Ui.pill(this, "Cancel", t.theirs, t.ink, t), ok = Ui.pill(this, "Use it", t.accent, t.ink, t);
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-2, -2); ol.leftMargin = Ui.dp(this, 10);
        btns.addView(no); btns.addView(ok, ol);
        body.addView(btns);

        ScrollView sc = new ScrollView(this);
        sc.addView(body);
        Dialog d = Ui.sheet(this, t, Theme.NAMES[which], sc);
        redraw.run();
        no.setOnClickListener(v -> d.dismiss());
        ok.setOnClickListener(v -> { d.dismiss(); commit(work); });
        d.show();
    }
}
