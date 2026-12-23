package io.github.jwillhub.tiles;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// The Today panel: swipe right from home. It holds real Android widgets from any app, over your wallpaper.
public class TodayActivity extends Activity {
    static final int HOST_ID = 4120;
    static final int REQ_BIND = 11, REQ_CONFIG = 12;
    static final int INK = 0xFFF3F1EC, SAND = 0xFFB9A274, DARK = 0xFF1B1B1B;

    private AppWidgetHost host;
    private AppWidgetManager awm;
    private SharedPreferences prefs;
    private LinearLayout list;
    private TextView empty, alarmLine;
    private Typeface serif, sans;
    private float dp;
    private int pendingId = -1;
    private GestureDetector swipe;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        WindowCompat.setDecorFitsSystemWindows(w, false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        dp = getResources().getDisplayMetrics().density;
        try { serif = Typeface.createFromAsset(getAssets(), "public/fonts/fraunces-700.ttf"); } catch (Exception e) { serif = Typeface.create(Typeface.SERIF, Typeface.BOLD); }
        try { sans = Typeface.createFromAsset(getAssets(), "public/fonts/inter-600.ttf"); } catch (Exception e) { sans = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); }
        prefs = getSharedPreferences("today", MODE_PRIVATE);
        awm = AppWidgetManager.getInstance(this);
        host = new TilesHost(this, HOST_ID);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x9E1C1E22);
        ScrollView sv = new ScrollView(this);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView hint = text("SWIPE LEFT TO GO BACK", 11, sans, 0xFFD9D6CF);
        hint.setLetterSpacing(0.09f);
        col.addView(hint);
        TextView h1 = text("Today", 40, serif, INK);
        h1.setPadding(0, px(4), 0, 0);
        col.addView(h1);
        TextView date = text(new SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(new Date()), 15, sans, 0xFFD9D6CF);
        date.setPadding(0, 0, 0, px(10));
        col.addView(date);

        alarmLine = text("", 22, serif, INK);
        LinearLayout alarmCard = card(0xFF8E4535);
        TextView aLabel = text("Next alarm", 12, sans, INK);
        alarmCard.addView(aLabel);
        alarmCard.addView(alarmLine);
        alarmCard.setOnClickListener(v -> {
            try { Intent i = new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS); i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); } catch (Exception ignored) {}
        });
        col.addView(alarmCard, lp(0));
        alarmCard.setTag("alarm");

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        empty = text("No widgets yet. Add one from any app, like your calendar, weather or music.", 14, sans, 0xFFD9D6CF);
        empty.setPadding(0, px(14), 0, px(4));
        col.addView(empty);

        TextView add = text("Add a widget", 15, sans, DARK);
        add.setGravity(Gravity.CENTER);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(SAND);
        pill.setCornerRadius(px(999));
        add.setBackground(pill);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(48));
        alp.gravity = Gravity.CENTER_HORIZONTAL;
        alp.topMargin = px(16);
        add.setPadding(px(24), 0, px(24), 0);
        add.setOnClickListener(v -> pickApp());
        col.addView(add, alp);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets s = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            col.setPadding(px(20) + s.left, s.top + px(28), px(20) + s.right, s.bottom + px(32));
            return WindowInsetsCompat.CONSUMED;
        });
        setContentView(root);

        swipe = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null) return false;
                float dx = e2.getX() - e1.getX(), dy = e2.getY() - e1.getY();
                if (dx < -px(70) && Math.abs(dx) > Math.abs(dy) * 1.4f) { finish(); return true; }
                return false;
            }
        });

        loadWidgets();
        showAlarm();
        if (getIntent() != null && getIntent().getBooleanExtra("add", false)) new Handler(Looper.getMainLooper()).postDelayed(this::pickApp, 350);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (swipe != null) swipe.onTouchEvent(ev);
        return super.dispatchTouchEvent(ev);
    }

    @Override protected void onStart() { super.onStart(); try { host.startListening(); } catch (Exception ignored) {} }
    @Override protected void onStop() { super.onStop(); try { host.stopListening(); } catch (Exception ignored) {} }
    @Override protected void onResume() { super.onResume(); showAlarm(); }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.tiles_stay, R.anim.tiles_slide_out_left);
    }

    private void showAlarm() {
        View card = getWindow().getDecorView().findViewWithTag("alarm");
        try {
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            AlarmManager.AlarmClockInfo next = am.getNextAlarmClock();
            if (next == null) { if (card != null) card.setVisibility(View.GONE); return; }
            Date d = new Date(next.getTriggerTime());
            String t = DateFormat.getTimeInstance(DateFormat.SHORT).format(d);
            long days = (next.getTriggerTime() - System.currentTimeMillis()) / 86400000L;
            String when = days >= 1 ? new SimpleDateFormat("EEE", Locale.getDefault()).format(d) + " " : "";
            alarmLine.setText(when + t);
            if (card != null) card.setVisibility(View.VISIBLE);
        } catch (Exception e) { if (card != null) card.setVisibility(View.GONE); }
    }

    // ---------- widgets on the panel ----------

    private List<Integer> ids() {
        List<Integer> l = new ArrayList<>();
        String s = prefs.getString("ids", "");
        for (String p : s.split(",")) { try { if (!p.isEmpty()) l.add(Integer.parseInt(p)); } catch (Exception ignored) {} }
        return l;
    }

    private void saveIds(List<Integer> l) { prefs.edit().putString("ids", TextUtils.join(",", l)).apply(); }

    private void loadWidgets() {
        list.removeAllViews();
        List<Integer> l = ids(), keep = new ArrayList<>();
        for (int id : l) {
            AppWidgetProviderInfo info = awm.getAppWidgetInfo(id);
            if (info == null) { try { host.deleteAppWidgetId(id); } catch (Exception ignored) {} continue; }
            keep.add(id);
            addView(id, info);
        }
        if (keep.size() != l.size()) saveIds(keep);
        empty.setVisibility(keep.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private int widthDp() {
        return Math.round(getResources().getDisplayMetrics().widthPixels / dp) - 40;
    }

    private int heightDp(int id, AppWidgetProviderInfo info) {
        int saved = prefs.getInt("h_" + id, 0);
        if (saved > 0) return saved;
        int min = Math.round(Math.max(info.minHeight, info.minResizeHeight) / dp);
        return Math.max(110, Math.min(420, min + 16));
    }

    private void addView(int id, AppWidgetProviderInfo info) {
        AppWidgetHostView v = host.createView(getApplicationContext(), id, info);
        int wd = widthDp(), hd = heightDp(id, info);
        try { v.updateAppWidgetSize(new Bundle(), wd, hd, wd, hd); } catch (Exception ignored) {}
        FrameLayout box = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x401C1E22);
        bg.setCornerRadius(px(18));
        box.setBackground(bg);
        box.setClipToOutline(true);
        box.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        box.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(hd));
        p.topMargin = px(10);
        box.setTag(id);
        if (v instanceof TilesHostView) ((TilesHostView) v).onLong = () -> widgetMenu(id, box);
        list.addView(box, p);
    }

    private void widgetMenu(int id, View box) {
        String[] items = {"Make taller", "Make shorter", "Move up", "Move down", "Remove"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setItems(items, (d, which) -> {
                    AppWidgetProviderInfo info = awm.getAppWidgetInfo(id);
                    if (info == null) { loadWidgets(); return; }
                    int h = heightDp(id, info);
                    List<Integer> l = ids();
                    int at = l.indexOf(id);
                    switch (which) {
                        case 0: prefs.edit().putInt("h_" + id, Math.min(620, h + 60)).apply(); break;
                        case 1: prefs.edit().putInt("h_" + id, Math.max(70, h - 60)).apply(); break;
                        case 2: if (at > 0) { Collections.swap(l, at, at - 1); saveIds(l); } break;
                        case 3: if (at >= 0 && at < l.size() - 1) { Collections.swap(l, at, at + 1); saveIds(l); } break;
                        default:
                            l.remove(Integer.valueOf(id));
                            saveIds(l);
                            prefs.edit().remove("h_" + id).apply();
                            try { host.deleteAppWidgetId(id); } catch (Exception ignored) {}
                    }
                    loadWidgets();
                })
                .show();
    }

    // ---------- adding a widget: pick the app, then the widget ----------

    private void pickApp() {
        final PackageManager pm = getPackageManager();
        List<AppWidgetProviderInfo> all;
        try { all = awm.getInstalledProviders(); } catch (Exception e) { all = new ArrayList<>(); }
        final Map<String, List<AppWidgetProviderInfo>> byApp = new LinkedHashMap<>();
        final Map<String, String> names = new LinkedHashMap<>();
        for (AppWidgetProviderInfo i : all) {
            String pkg = i.provider.getPackageName();
            if (pkg.equals(getPackageName())) continue;
            if (!byApp.containsKey(pkg)) {
                byApp.put(pkg, new ArrayList<>());
                String n = pkg;
                try { n = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); } catch (Exception ignored) {}
                names.put(pkg, n);
            }
            byApp.get(pkg).add(i);
        }
        final List<String> pkgs = new ArrayList<>(byApp.keySet());
        Collections.sort(pkgs, (a, b) -> names.get(a).compareToIgnoreCase(names.get(b)));
        if (pkgs.isEmpty()) {
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setMessage("No apps on this phone offer widgets.").setPositiveButton("OK", null).show();
            return;
        }
        String[] labels = new String[pkgs.size()];
        for (int n = 0; n < pkgs.size(); n++) {
            int c = byApp.get(pkgs.get(n)).size();
            labels[n] = names.get(pkgs.get(n)) + (c > 1 ? "  (" + c + ")" : "");
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Pick an app")
                .setItems(labels, (d, which) -> pickWidget(byApp.get(pkgs.get(which)), names.get(pkgs.get(which))))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pickWidget(final List<AppWidgetProviderInfo> ws, String app) {
        if (ws.size() == 1) { bindWidget(ws.get(0)); return; }
        String[] labels = new String[ws.size()];
        for (int n = 0; n < ws.size(); n++) {
            AppWidgetProviderInfo i = ws.get(n);
            String l = String.valueOf(i.loadLabel(getPackageManager()));
            int cw = Math.max(1, Math.round((i.minWidth / dp + 30) / 70f)), ch = Math.max(1, Math.round((i.minHeight / dp + 30) / 70f));
            labels[n] = l + "  ·  " + cw + " x " + ch;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(app)
                .setItems(labels, (d, which) -> bindWidget(ws.get(which)))
                .setNegativeButton("Back", (d, w) -> pickApp())
                .show();
    }

    private void bindWidget(AppWidgetProviderInfo info) {
        int id = host.allocateAppWidgetId();
        pendingId = id;
        boolean ok = false;
        try { ok = awm.bindAppWidgetIdIfAllowed(id, info.getProfile(), info.provider, null); } catch (Exception ignored) {}
        if (ok) { configureOrAdd(id); return; }
        Intent i = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider);
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile());
        try { startActivityForResult(i, REQ_BIND); }
        catch (Exception e) { host.deleteAppWidgetId(id); pendingId = -1; }
    }

    private void configureOrAdd(int id) {
        AppWidgetProviderInfo info = awm.getAppWidgetInfo(id);
        if (info == null) { host.deleteAppWidgetId(id); return; }
        boolean optional = Build.VERSION.SDK_INT >= 31 && (info.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0;
        if (info.configure != null && !optional) {
            pendingId = id;
            try { host.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIG, null); return; }
            catch (Exception ignored) {}
        }
        keep(id);
    }

    private void keep(int id) {
        List<Integer> l = ids();
        if (!l.contains(id)) l.add(id);
        saveIds(l);
        pendingId = -1;
        loadWidgets();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        int id = pendingId;
        if (data != null) id = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        if (id < 0) return;
        if (req == REQ_BIND) {
            if (res == RESULT_OK) configureOrAdd(id);
            else { try { host.deleteAppWidgetId(id); } catch (Exception ignored) {} pendingId = -1; }
        } else if (req == REQ_CONFIG) {
            if (res == RESULT_OK) keep(id);
            else { try { host.deleteAppWidgetId(id); } catch (Exception ignored) {} pendingId = -1; }
        }
    }

    // ---------- small helpers ----------

    private int px(float v) { return Math.round(v * dp); }

    private TextView text(String s, float sp, Typeface tf, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    private LinearLayout card(int color) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(18));
        c.setBackground(g);
        c.setPadding(px(14), px(12), px(14), px(14));
        return c;
    }

    private LinearLayout.LayoutParams lp(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = px(top);
        return p;
    }

    // Host that makes widget views which answer a long press with the widget menu
    static class TilesHost extends AppWidgetHost {
        TilesHost(Context c, int id) { super(c, id); }
        @Override
        protected AppWidgetHostView onCreateView(Context c, int id, AppWidgetProviderInfo info) { return new TilesHostView(c); }
    }

    static class TilesHostView extends AppWidgetHostView {
        Runnable onLong;
        private final Handler h = new Handler(Looper.getMainLooper());
        private float sx, sy;
        private boolean fired;
        private final int slop;
        private final Runnable longer = () -> {
            fired = true;
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            if (onLong != null) onLong.run();
        };

        TilesHostView(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    sx = ev.getX(); sy = ev.getY(); fired = false;
                    h.postDelayed(longer, ViewConfiguration.getLongPressTimeout() + 100);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(ev.getX() - sx) > slop || Math.abs(ev.getY() - sy) > slop) h.removeCallbacks(longer);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(longer);
                    break;
            }
            return fired;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_UP || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) h.removeCallbacks(longer);
            return fired || super.onTouchEvent(ev);
        }
    }
}
