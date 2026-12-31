package io.github.jwillhub.uacallin;

import android.os.Bundle;
import android.view.View;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    private int lastKb = -1;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            getWindow().setStatusBarColor(0xFF0B5CAB);
            getWindow().setNavigationBarColor(0xFF0B5CAB);
        } catch (Exception ignored) {}


        // Tell the page how tall the keyboard is (in CSS pixels), so it can move text boxes above it
        final View decor = getWindow().getDecorView();
        ViewCompat.setOnApplyWindowInsetsListener(decor, (v, insets) -> {
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            int px = Math.max(0, ime.bottom - nav.bottom);
            float density = getResources().getDisplayMetrics().density;
            int css = Math.round(px / density);
            if (css != lastKb) {
                lastKb = css;
                WebView web = getBridge() != null ? getBridge().getWebView() : null;
                if (web != null) web.post(() -> web.evaluateJavascript("window.uaKb && window.uaKb(" + css + ")", null));
            }
            return ViewCompat.onApplyWindowInsets(v, insets);
        });

        // Android's back: close an open sheet or the Clients screen first, then leave the app
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView web = getBridge() != null ? getBridge().getWebView() : null;
                if (web == null) { leave(); return; }
                web.evaluateJavascript("window.uaBack ? String(window.uaBack()) : 'false'", r -> {
                    if (!"\"true\"".equals(r)) leave();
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
