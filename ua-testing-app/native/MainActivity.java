package io.github.jwillhub.uadesk;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.getcapacitor.BridgeActivity;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends BridgeActivity {
    // Android's "Save to" screen for backups and spreadsheet files. Registered here because Android only allows it before the screen starts.
    ActivityResultLauncher<Intent> saver;
    String pendingText = null;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        saver = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            boolean ok = false;
            String text = pendingText;
            pendingText = null;
            Uri uri = result.getData() != null ? result.getData().getData() : null;
            if (result.getResultCode() == RESULT_OK && uri != null && text != null) {
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os != null) { os.write(text.getBytes(StandardCharsets.UTF_8)); ok = true; }
                } catch (Exception ignored) {}
            }
            tellPage("window.UANativeSaved&&UANativeSaved(" + ok + ")");
        });
        registerPlugin(UANativePlugin.class); // gives the page its UANative helper (saving files, bar colors)
        super.onCreate(savedInstanceState);
        try {
            getWindow().setStatusBarColor(0xFF0B0D10);
            getWindow().setNavigationBarColor(0xFF0B0D10);
        } catch (Exception ignored) {}

        // Android's back: close the open panel first, then go back to Today, then leave the app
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

    void tellPage(String js) {
        runOnUiThread(() -> {
            try { getBridge().getWebView().evaluateJavascript(js, null); } catch (Exception ignored) {}
        });
    }
}
