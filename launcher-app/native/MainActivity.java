package io.github.jwillhub.tiles;

import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;

// The home screen. It draws over the phone's own wallpaper and tells the page how much room the bars take.
public class MainActivity extends BridgeActivity {
    static volatile int top = 24, bottom = 24, left = 0, right = 0, ime = 0;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(LauncherPlugin.class);
        super.onCreate(savedInstanceState);
        Window w = getWindow();
        try {
            WindowCompat.setDecorFitsSystemWindows(w, false);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= 29) {
                w.setNavigationBarContrastEnforced(false);
                w.setStatusBarContrastEnforced(false);
            }
            WindowInsetsControllerCompat c = new WindowInsetsControllerCompat(w, w.getDecorView());
            c.setAppearanceLightStatusBars(false);
            c.setAppearanceLightNavigationBars(false);
        } catch (Exception ignored) {}

        final WebView web = getBridge() != null ? getBridge().getWebView() : null;
        if (web != null) {
            web.setBackgroundColor(Color.TRANSPARENT);
            web.setOverScrollMode(View.OVER_SCROLL_NEVER);
            web.setVerticalScrollBarEnabled(false);
            web.setHorizontalScrollBarEnabled(false);
            if (web.getParent() instanceof View) ((View) web.getParent()).setBackgroundColor(Color.TRANSPARENT);
        }

        // The page lays itself out under the status and navigation bars; it gets their sizes here (in CSS pixels)
        View content = findViewById(android.R.id.content);
        if (content != null) {
            content.setBackgroundColor(Color.TRANSPARENT);
            ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
                Insets s = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                Insets k = insets.getInsets(WindowInsetsCompat.Type.ime());
                float d = getResources().getDisplayMetrics().density;
                top = Math.round(s.top / d);
                bottom = Math.round(s.bottom / d);
                left = Math.round(s.left / d);
                right = Math.round(s.right / d);
                ime = Math.round(Math.max(0, k.bottom - s.bottom) / d);
                pushInsets();
                return WindowInsetsCompat.CONSUMED;
            });
        }

        applyOrientation();

        // Back closes whatever is open on the page. Home never closes itself.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView v = getBridge() != null ? getBridge().getWebView() : null;
                if (v != null) v.evaluateJavascript("window.tilesBack && window.tilesBack()", null);
            }
        });
    }

    void pushInsets() {
        WebView v = getBridge() != null ? getBridge().getWebView() : null;
        if (v == null) return;
        String js = "window.setInsets && window.setInsets(" + top + "," + bottom + "," + left + "," + right + "," + ime + ")";
        v.post(() -> v.evaluateJavascript(js, null));
    }

    void applyOrientation() {
        boolean rotate = getSharedPreferences(LauncherPlugin.PREFS, MODE_PRIVATE).getBoolean("rotate", false);
        try {
            setRequestedOrientation(rotate
                    ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                    : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
        } catch (Exception ignored) {}
    }

    @Override
    protected void onNewIntent(Intent intent) {
        // Pressing home while already on home (focused, not coming back from another app)
        boolean already = hasWindowFocus() && (intent.getFlags() & Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) == 0;
        super.onNewIntent(intent);
        boolean isHome = Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME);
        LauncherPlugin p = LauncherPlugin.instance;
        if (p != null && isHome) p.sendHome(already);
    }

    @Override
    public void onResume() {
        super.onResume();
        LauncherPlugin p = LauncherPlugin.instance;
        if (p != null) p.sendResume();
    }
}
