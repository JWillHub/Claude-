package io.github.jwillhub.carmode;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;

// Opens Car mode from the background (when the car's Bluetooth connects).
// Android only lets an app open a screen from the background in a few cases. Two are used here:
//  1. "Display over other apps" is allowed: Car mode puts up a 1-pixel see-through window for a moment
//     (Android 15 and later want a visible window) and opens the screen.
//  2. Always: a notification "Your car connected. Tap to open Car mode", which also asks to open full screen.
public class CarLauncher {
    public static final int NOTIFY_ID = 4127;
    private static final String CHANNEL = "car_connect";

    public static void open(Context ctx, Runnable done) { open(ctx, done, true, 250); }

    // after starting music: Car mode comes back on top (only with "Appear on top" allowed; no notice)
    public static void bringBack(Context ctx, long delay) { open(ctx, null, false, delay); }

    private static void open(Context ctx, Runnable done, boolean fromCar, long delay) {
        final Context app = ctx.getApplicationContext();
        Intent open = new Intent(app, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (fromCar) open.putExtra("fromCar", true);

        if (fromCar) postNotice(app, open);

        Handler h = new Handler(Looper.getMainLooper());
        boolean overlay = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(app);
        if (!overlay) { if (done != null) done.run(); return; }

        View dot = null;
        WindowManager wm = null;
        try {
            wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
            int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(1, 1, type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT);
            dot = new View(app);
            wm.addView(dot, lp);
        } catch (Exception e) {
            dot = null;
        }
        final View fDot = dot;
        final WindowManager fWm = wm;
        // give the window a moment to show, then open the screen
        h.postDelayed(() -> {
            if (!fromCar && MainActivity.visible) {
                if (fDot != null && fWm != null) { try { fWm.removeView(fDot); } catch (Exception ignored) {} }
                return;
            }
            try { app.startActivity(open); } catch (Exception ignored) {}
            h.postDelayed(() -> {
                if (fDot != null && fWm != null) { try { fWm.removeView(fDot); } catch (Exception ignored) {} }
                if (done != null) done.run();
            }, 1500);
        }, delay);
    }

    private static void postNotice(Context app, Intent open) {
        try {
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "Car connected", NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("Opens Car mode when your car's Bluetooth connects");
                nm.createNotificationChannel(ch);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent pi = PendingIntent.getActivity(app, 1, open, flags);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(app, CHANNEL) : new Notification.Builder(app);
            b.setSmallIcon(R.drawable.car_note)
                    .setContentTitle("Your car connected")
                    .setContentText("Tap to open Car mode")
                    .setContentIntent(pi)
                    .setFullScreenIntent(pi, true)
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_NAVIGATION)
                    .setTimeoutAfter(10 * 60 * 1000L);
            if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_HIGH);
            nm.notify(NOTIFY_ID, b.build());
        } catch (Exception ignored) {}
    }
}
