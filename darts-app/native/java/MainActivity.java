package io.github.jwillhub.darts;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.webkit.JavascriptInterface;
import java.util.ArrayList;
import org.json.JSONObject;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    private static final int MIC_ASK = 4201;
    private SpeechRecognizer recognizer;

    // Voice entry: the page calls DartsVoice.start(); words come back through window.dartsVoice(kind, text)
    private void toPage(String kind, String text) {
        WebView web = getBridge() != null ? getBridge().getWebView() : null;
        if (web == null) return;
        String js = "window.dartsVoice&&window.dartsVoice(" + JSONObject.quote(kind) + "," + JSONObject.quote(text == null ? "" : text) + ")";
        web.post(() -> web.evaluateJavascript(js, null));
    }
    private void listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { toPage("error", "unavailable"); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC_ASK);
            return;
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle b) { toPage("ready", ""); }
                public void onBeginningOfSpeech() {}
                public void onRmsChanged(float v) {}
                public void onBufferReceived(byte[] b) {}
                public void onEndOfSpeech() { toPage("end", ""); }
                public void onError(int code) { toPage("error", String.valueOf(code)); }
                public void onResults(Bundle b) { toPage("final", joined(b)); }
                public void onPartialResults(Bundle b) { toPage("partial", joined(b)); }
                public void onEvent(int t, Bundle b) {}
            });
        }
        Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
        it.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        it.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        recognizer.startListening(it);
    }
    private static String joined(Bundle b) {   // every guess the phone heard, best first, split by |
        ArrayList<String> list = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return list == null ? "" : android.text.TextUtils.join("|", list);
    }
    public class Voice {
        @JavascriptInterface public boolean available() { return SpeechRecognizer.isRecognitionAvailable(MainActivity.this); }
        @JavascriptInterface public void start() { runOnUiThread(MainActivity.this::listen); }
        @JavascriptInterface public void stop() { runOnUiThread(() -> { if (recognizer != null) recognizer.stopListening(); }); }
    }
    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code != MIC_ASK) return;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) listen();
        else toPage("error", "denied");
    }
    @Override
    public void onDestroy() {
        if (recognizer != null) { recognizer.destroy(); recognizer = null; }
        super.onDestroy();
    }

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
        try {
            WebView web = getBridge() != null ? getBridge().getWebView() : null;
            if (web != null) web.addJavascriptInterface(new Voice(), "DartsVoice");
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
