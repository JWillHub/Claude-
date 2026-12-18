package io.github.jwillhub.beam;

import android.os.Bundle;
import android.view.KeyEvent;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.PluginHandle;

public class MainActivity extends BridgeActivity {
    private boolean resumed = false;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(TvNetPlugin.class);      // talking to the TVs
        registerPlugin(BeamUpdatePlugin.class); // app updates
        super.onCreate(savedInstanceState);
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

    @Override public void onResume() { super.onResume(); resumed = true; }
    @Override public void onPause() { resumed = false; super.onPause(); }

    // While Beam is open, the phone's own volume buttons turn the TV up and down (can be switched off in settings)
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (resumed && TvNetPlugin.volumeKeys && (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                try {
                    PluginHandle h = getBridge().getPlugin("TvNet");
                    if (h != null) ((TvNetPlugin) h.getInstance()).volumeKey(k == KeyEvent.KEYCODE_VOLUME_UP ? "up" : "down");
                } catch (Exception ignored) {}
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
