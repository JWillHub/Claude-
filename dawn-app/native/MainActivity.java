package io.github.jwillhub.dawn;

import android.os.Bundle;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(DawnPlugin.class);       // alarms, settings and permissions
        registerPlugin(DawnUpdatePlugin.class); // app updates
        super.onCreate(savedInstanceState);
        Scheduler.channels(this);
        Scheduler.schedule(this);   // make sure the next alarm is lined up whenever the app opens
        try {
            getWindow().setStatusBarColor(0xFF000000);
            getWindow().setNavigationBarColor(0xFF000000);
        } catch (Exception ignored) {}

        // Android's back: close an open sheet first, then leave the app
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView web = getBridge() != null ? getBridge().getWebView() : null;
                if (web == null) { leave(); return; }
                web.evaluateJavascript("window.rcBack ? String(window.rcBack()) : 'false'", result -> {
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

    // Opening Dawn while an alarm rings brings up the alarm screen, so Snooze and Dismiss are right there
    @Override
    public void onResume() {
        super.onResume();
        if (RingService.ringingIds != null && System.currentTimeMillis() - RingActivity.actedAt > 3000) {
            try { startActivity(new android.content.Intent(this, RingActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
        }
    }
}
