package io.github.jwillhub.messages;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.inputmethod.InputMethodManager;
import android.view.View;

/** Shared by every screen: the saved colors, moving background, full-screen layout and live refresh when texts change. */
abstract class Base extends Activity {
    static int themeVersion = 0;
    Theme t;
    int myVersion;
    final Handler main = new Handler(Looper.getMainLooper());
    private ContentObserver watcher;
    private final Runnable refresh = this::onDataChanged;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        t = Theme.load(this);
        myVersion = themeVersion;
        Ui.edgeToEdge(this, t);
        fade(this);
    }

    /** every screen fades in and out */
    static void fade(Activity a) {
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            a.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, android.R.anim.fade_in, android.R.anim.fade_out);
            a.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, android.R.anim.fade_in, android.R.anim.fade_out);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (myVersion != themeVersion) { recreate(); return; }
        if (watcher == null) {
            watcher = new ContentObserver(main) {
                @Override public void onChange(boolean self) { main.removeCallbacks(refresh); main.postDelayed(refresh, 250); }
            };
            try { getContentResolver().registerContentObserver(Uri.parse("content://mms-sms/"), true, watcher); } catch (Exception ignored) { }
            try { getContentResolver().registerContentObserver(Uri.parse("content://sms/"), true, watcher); } catch (Exception ignored) { }
        }
    }

    @Override protected void onPause() {
        super.onPause();
        if (watcher != null) { getContentResolver().unregisterContentObserver(watcher); watcher = null; }
    }

    void onDataChanged() { }

    /** every screen sits on the background color, with the floating specks when they're on */
    @Override public void setContentView(View v) {
        android.widget.FrameLayout holder = new android.widget.FrameLayout(this);
        holder.setBackgroundColor(t.bg);
        if (Specks.on(this)) holder.addView(new Specks(this, t), new android.widget.FrameLayout.LayoutParams(-1, -1));
        holder.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -1));
        super.setContentView(holder);
    }

    static boolean isDefault(Context c) {
        RoleManager rm = c.getSystemService(RoleManager.class);
        return rm != null && rm.isRoleHeld(RoleManager.ROLE_SMS);
    }

    void hideKeyboard(View v) {
        InputMethodManager im = getSystemService(InputMethodManager.class);
        if (im != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    static final java.util.concurrent.ExecutorService LOAD = java.util.concurrent.Executors.newFixedThreadPool(2);
    void bg(Runnable r) { LOAD.execute(r); }
    void ui(Runnable r) { main.post(() -> { if (!isFinishing() && !isDestroyed()) r.run(); }); }
}
