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

    private void noteLaunch(Intent i) {
        if (i != null && i.getBooleanExtra("fromCar", false)) {
            CarPlugin.openedByCar = true;
            i.removeExtra("fromCar");
        }
    }
}
