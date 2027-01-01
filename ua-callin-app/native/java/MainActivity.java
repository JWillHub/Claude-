package io.github.jwillhub.uacallin;

import android.graphics.Color;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.view.View;
import android.webkit.WebView;
import java.util.List;
import androidx.activity.OnBackPressedCallback;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    private int lastKb = -1;
    private boolean animating = false;

    private void sendKeyboard(WindowInsetsCompat insets) {
        Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
        Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
        int px = Math.max(0, ime.bottom - nav.bottom);
        int css = Math.round(px / getResources().getDisplayMetrics().density);
        if (css == lastKb) return;
        lastKb = css;
        WebView web = getBridge() != null ? getBridge().getWebView() : null;
        if (web != null) web.evaluateJavascript("window.uaKb && window.uaKb(" + css + ")", null);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            getWindow().setStatusBarColor(0xFF0B5CAB);
            getWindow().setNavigationBarColor(0xFF0B5CAB);
        } catch (Exception ignored) {}

        // The page's Look setting picks the colors of the status bar and the navigation bar
        WebView webv = getBridge() != null ? getBridge().getWebView() : null;
        if (webv != null) {
            webv.addJavascriptInterface(new Object() {
                @JavascriptInterface
                public void bars(String top, String bottom, boolean lightBottom) {
                    runOnUiThread(() -> setBars(top, bottom, lightBottom));
                }
            }, "UaNative");
            // in case the page was already running before the bridge was added
            webv.postDelayed(() -> webv.evaluateJavascript("window.uaBars && window.uaBars()", null), 1500);
        }


        // Tell the page how tall the keyboard is (in CSS pixels) on every frame of its slide, so text boxes
        // move up with it smoothly. The app draws behind the keyboard and the page makes room itself.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        final View decor = getWindow().getDecorView();
        ViewCompat.setOnApplyWindowInsetsListener(decor, (v, insets) -> {
            if (!animating) sendKeyboard(insets);
            return ViewCompat.onApplyWindowInsets(v, insets);
        });
        ViewCompat.setWindowInsetsAnimationCallback(decor, new WindowInsetsAnimationCompat.Callback(
                WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            @Override
            public void onPrepare(WindowInsetsAnimationCompat animation) { animating = true; }
            @Override
            public WindowInsetsCompat onProgress(WindowInsetsCompat insets, List<WindowInsetsAnimationCompat> running) {
                sendKeyboard(insets);
                return insets;
            }
            @Override
            public void onEnd(WindowInsetsAnimationCompat animation) {
                animating = false;
                WindowInsetsCompat now = ViewCompat.getRootWindowInsets(decor);
                if (now != null) sendKeyboard(now);
            }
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

    private void setBars(String top, String bottom, boolean lightBottom) {
        try {
            getWindow().setStatusBarColor(Color.parseColor(top));
            getWindow().setNavigationBarColor(Color.parseColor(bottom));
            WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            c.setAppearanceLightStatusBars(false);
            c.setAppearanceLightNavigationBars(lightBottom);
        } catch (Exception ignored) {}
    }
}
