package stub;

import android.app.Activity;
import android.content.Intent;
import android.os.*;
import android.util.Log;
import android.widget.*;

/** Shows "Dictation" at once and "Voice Mode" (a label in a clickable parent) after 1.5 s, like a cold start. */
public class Stub extends Activity {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); show(getIntent()); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); show(i); }
    private void show(Intent i) {
        Log.i("Stub", "opened " + i.getDataString());
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(17);
        root.addView(button("Dictation", "WRONG"));
        setContentView(root);
        new Handler(Looper.getMainLooper()).postDelayed(() -> root.addView(button("Voice Mode", "VOICE STARTED")), 1500);
    }
    private FrameLayout button(String label, String says) {
        FrameLayout f = new FrameLayout(this);
        TextView t = new TextView(this);
        t.setText("()"); t.setTextSize(40); t.setContentDescription(label);
        f.addView(t); f.setPadding(40, 40, 40, 40);
        f.setOnClickListener(v -> { Log.i("Stub", says); t.setText(says); });
        return f;
    }
}
