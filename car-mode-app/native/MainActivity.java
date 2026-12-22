package io.github.jwillhub.carmode;

import android.app.NotificationManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    static volatile boolean visible = false;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(CarPlugin.class);
        super.onCreate(savedInstanceState);
        try {
            getWindow().setStatusBarColor(0xFF0A0A0B);
            getWindow().setNavigationBarColor(0xFF0A0A0B);
            // the screen stays on while Car mode is open, and it shows over the lock screen in the car
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        } catch (Exception ignored) {}
        applyOrientation(this);
        noteLaunch(getIntent());

        // Android's back: close settings first, then leave the app
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView web = getBridge() != null ? getBridge().getWebView() : null;
                if (web == null) { leave(); return; }
                web.evaluateJavascript("window.carBack ? String(window.carBack()) : 'false'", result -> {
                    if (!"\"true\"".equals(result)) leave();
                });
            }
            private void leave() {
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                setEnabled(true);
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        noteLaunch(intent);
        CarPlugin p = CarPlugin.instance;
        if (p != null && CarPlugin.openedByCar) p.emitCarOpen();
    }

    @Override
    public void onResume() {
        super.onResume();
        visible = true;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(CarLauncher.NOTIFY_ID);
        } catch (Exception ignored) {}
    }

    @Override
    public void onPause() { visible = false; super.onPause(); }

    // "auto" turns with the phone even when auto-rotate is off (a car mount needs it); "landscape" or "portrait" stays put
    static void applyOrientation(android.app.Activity a) {
        String mode = a.getSharedPreferences(CarPlugin.PREFS, MODE_PRIVATE).getString("orientation", "auto");
        int o;
        if ("landscape".equals(mode)) o = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        else if ("portrait".equals(mode)) o = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT;
        else o = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR;
        try { a.setRequestedOrientation(o); } catch (Exception ignored) {}
    }

    private void noteLaunch(Intent i) {
        if (i != null && i.getBooleanExtra("fromCar", false)) {
            CarPlugin.openedByCar = true;
            i.removeExtra("fromCar");
        }
    }
}
