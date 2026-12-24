package io.github.jwillhub.edgepanel;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/** Keeps the handle on screen over every app, and opens the panel from it. */
public class EdgeService extends Service {
    static final String RELOAD = "reload", OPEN = "open";
    static EdgeService self;
    private WindowManager wm;
    private HandleView handle;
    private WindowManager.LayoutParams lp;
    private Panel panel;
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { closePanel(); }
    };

    static void start(Context c) {
        if (!Settings.canDrawOverlays(c) || !Prefs.on(c)) return;
        try { c.startForegroundService(new Intent(c, EdgeService.class)); }
        catch (Exception e) { Log.w("Edge", "could not start", e); }
    }
    static void stop(Context c) { c.stopService(new Intent(c, EdgeService.class)); }
    static void send(Context c, String action) {
        if (self != null) self.handle(action); else if (OPEN.equals(action)) start(c);
    }

    @Override public void onCreate() {
        super.onCreate();
        self = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("edge", "Edge panel running", NotificationManager.IMPORTANCE_MIN));
        Notification n = new Notification.Builder(this, "edge")
                .setSmallIcon(R.drawable.ic_note)
                .setContentTitle("Glass Edge is on")
                .setContentText("Tap to change the handle, your apps or people")
                .setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
        wm = getSystemService(WindowManager.class);
        Tools.watchTorch(this);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        addHandle();
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY; }
        if (i != null && i.getAction() != null) handle(i.getAction());
        return START_STICKY;
    }

    private void handle(String action) {
        if (RELOAD.equals(action)) { place(); if (panel != null) panel.refresh(); }
        else if (OPEN.equals(action)) openPanel();
    }

    private void addHandle() {
        handle = new HandleView(this, new HandleView.Open() {
            @Override public void tap() { openPanel(); }
            @Override public void dragStart() { openPanel(true); }
            @Override public void drag(float px) { if (panel != null) panel.drag(px); }
            @Override public void dragEnd(float px, float v) { if (panel != null) panel.settle(px, v); }
        });
        lp = new WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.setTitle("Glass Edge handle");
        place();
        try { wm.addView(handle, lp); } catch (Exception e) { Log.w("Edge", "no overlay", e); stopSelf(); }
    }

    /** puts the handle where the settings say */
    private void place() {
        if (handle == null) return;
        boolean right = Prefs.right(this);
        handle.style(right, Prefs.thick(this), Prefs.color(this), Prefs.opacity(this));
        Rect b = wm.getCurrentWindowMetrics().getBounds();
        int h = Ui.dp(this, Prefs.len(this)) + 2 * Ui.dp(this, 14);
        lp.width = handle.touchWidth();
        lp.height = h;
        lp.gravity = Gravity.TOP | (right ? Gravity.RIGHT : Gravity.LEFT);
        lp.x = 0;
        lp.y = Math.max(0, Math.min(b.height() - h, Math.round(b.height() * Prefs.pos(this) / 100f) - h / 2));
        if (handle.isAttachedToWindow()) wm.updateViewLayout(handle, lp);
    }

    void openPanel() { openPanel(false); }

    void openPanel(boolean dragged) {
        if (panel != null) return;
        // fade the line out but keep its window on screen, so the finger that's pulling the panel isn't cut off
        handle.setAlpha(0f);
        panel = new Panel(this, () -> { panel = null; if (handle != null) handle.setAlpha(Prefs.opacity(this) / 100f); });
        panel.show(dragged);
        Log.i("Edge", "panel opened");
    }

    void closePanel() { if (panel != null) panel.close(); }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        place();
        closePanel();
    }

    @Override public void onDestroy() {
        self = null;
        try { unregisterReceiver(screenOff); } catch (Exception ignored) { }
        closePanel();
        if (handle != null && handle.isAttachedToWindow()) wm.removeView(handle);
        handle = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
