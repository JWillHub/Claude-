package io.github.jwillhub.darts;

import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Black behind the status bar and the navigation bar too, so no gray strips show at the top or bottom
        // (newer Android draws apps edge to edge and ignores the bar colors, showing the window behind instead).
        try {
            getWindow().getDecorView().setBackgroundColor(Color.BLACK);
            getWindow().setStatusBarColor(Color.BLACK);
            getWindow().setNavigationBarColor(Color.BLACK);
            WebView web = getBridge() != null ? getBridge().getWebView() : null;
            if (web != null) {
                web.setBackgroundColor(Color.BLACK);
                if (web.getParent() instanceof View) ((View) web.getParent()).setBackgroundColor(Color.BLACK);
            }
            WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            bars.setAppearanceLightStatusBars(false);       // white clock and icons on the black bar
            bars.setAppearanceLightNavigationBars(false);
        } catch (Exception ignored) {}
        // keep the screen awake while a game is open
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // Android's back: close the menu first, open the menu from the game, then leave the app
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView web = getBridge() != null ? getBridge().getWebView() : null;
                if (web == null) { leave(); return; }
                web.evaluateJavascript("window.dartsBack ? String(window.dartsBack()) : 'false'", r -> {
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
