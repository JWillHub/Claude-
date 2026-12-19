package io.github.jwillhub.ledger;

import android.os.Bundle;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(LedgerCalPlugin.class); // Outlook sync through the phone's calendar
        super.onCreate(savedInstanceState);
        try {
            getWindow().setStatusBarColor(0xFF0A0A0A);
            getWindow().setNavigationBarColor(0xFF0A0A0A);
        } catch (Exception ignored) {}

        // Android's back: close an open sheet or the settings page first, then leave the app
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
}
