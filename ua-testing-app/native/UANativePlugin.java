package io.github.jwillhub.uadesk;

import android.content.Intent;
import android.webkit.JavascriptInterface;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.Plugin;
import com.getcapacitor.annotation.CapacitorPlugin;

// Adds window.UANative to the page: a plain Android bridge object, so the page keeps its strict
// security policy that blocks every network connection. Nothing here sends anything anywhere.
@CapacitorPlugin(name = "UANative")
public class UANativePlugin extends Plugin {

    @Override
    public void load() {
        // runs before the page loads, so UANative is there from the page's first line
        getBridge().getWebView().addJavascriptInterface(new Api(), "UANative");
    }

    class Api {
        // Backup or spreadsheet file: opens Android's "Save to" screen (Downloads, Drive, ...). The page hears back through UANativeSaved(ok).
        @JavascriptInterface
        public void saveFile(String name, String mime, String text) {
            MainActivity a = (MainActivity) getActivity();
            a.runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType(mime == null || mime.isEmpty() ? "application/octet-stream" : mime);
                i.putExtra(Intent.EXTRA_TITLE, name);
                a.pendingText = text;
                try { a.saver.launch(i); }
                catch (Exception e) { a.pendingText = null; a.tellPage("window.UANativeSaved&&UANativeSaved(false)"); }
            });
        }

        // Status bar and navigation bar: dark icons on the light look, light icons on the dark look
        @JavascriptInterface
        public void setBars(boolean light) {
            getActivity().runOnUiThread(() -> {
                try {
                    android.view.Window w = getActivity().getWindow();
                    int color = light ? 0xFFF4F6F8 : 0xFF0B0D10;
                    w.setStatusBarColor(color);
                    w.setNavigationBarColor(color);
                    WindowInsetsControllerCompat c = new WindowInsetsControllerCompat(w, w.getDecorView());
                    c.setAppearanceLightStatusBars(light);
                    c.setAppearanceLightNavigationBars(light);
                    w.getDecorView().setBackgroundColor(color);
                } catch (Exception ignored) {}
            });
        }
    }
}
