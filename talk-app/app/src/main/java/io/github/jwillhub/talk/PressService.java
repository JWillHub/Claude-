package io.github.jwillhub.talk;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;
import java.util.Locale;
import java.util.Set;

/**
 * Presses the voice button in the Claude app, once, right after the person taps Talk.
 * It looks at the screen only in those few seconds, and only when Claude is in front.
 */
public class PressService extends AccessibilityService {
    static final String CLAUDE = "com.anthropic.claude";
    // Labels Claude has used for its voice button. If an update renames it, add the new name here.
    private static final Set<String> LABELS = Set.of("voice mode", "talk with claude", "talk to claude",
            "start voice mode", "use voice mode", "start voice chat");
    private static final long LIMIT = 10000, SETTLE = 900, EVERY = 150;

    private static PressService live;
    private static long armedAt; // 0: idle

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long claudeSince;
    private final Runnable look = this::look;

    static boolean isOn(Context c) {
        String on = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (on == null) return false;
        ComponentName me = new ComponentName(c, PressService.class);
        for (String s : on.split(":")) if (me.equals(ComponentName.unflattenFromString(s))) return true;
        return false;
    }

    static void arm() {
        armedAt = SystemClock.uptimeMillis();
        if (live != null) live.begin();
    }

    @Override protected void onServiceConnected() {
        live = this;
        if (armedAt != 0) begin();
    }

    private void begin() {
        claudeSince = 0;
        handler.removeCallbacks(look);
        handler.postDelayed(look, EVERY);
    }

    private void look() {
        long now = SystemClock.uptimeMillis();
        if (armedAt == 0) return;
        if (now - armedAt > LIMIT) {
            armedAt = 0;
            Log.i("Talk", "gave up");
            Toast.makeText(this, R.string.not_found, Toast.LENGTH_LONG).show();
            return;
        }
        AccessibilityNodeInfo root = claude();
        if (root == null) {
            claudeSince = 0;
        } else {
            if (claudeSince == 0) claudeSince = now;
            // let the new chat replace whatever chat was open before
            if (now - claudeSince >= SETTLE) {
                AccessibilityNodeInfo button = find(root, 0);
                if (button != null && button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    armedAt = 0;
                    Log.i("Talk", "pressed");
                    return;
                }
            }
        }
        handler.postDelayed(look, EVERY);
    }

    /** Claude's window, or null while it is not on screen. */
    private AccessibilityNodeInfo claude() {
        AccessibilityNodeInfo r = getRootInActiveWindow();
        if (isClaude(r)) return r;
        for (AccessibilityWindowInfo w : getWindows()) // the system can be late to call a new window active
            if (w.isFocused() && isClaude(r = w.getRoot())) return r;
        return null;
    }

    private static boolean isClaude(AccessibilityNodeInfo r) {
        return r != null && CLAUDE.contentEquals(String.valueOf(r.getPackageName()));
    }

    /** The clickable node that is, or holds, the voice button. */
    private static AccessibilityNodeInfo find(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 60) return null;
        if (n.isVisibleToUser() && (named(n.getContentDescription()) || named(n.getText()))) {
            AccessibilityNodeInfo p = n;
            for (int i = 0; p != null && i < 4; i++, p = p.getParent()) if (p.isClickable() && p.isEnabled()) return p;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo hit = find(n.getChild(i), depth + 1);
            if (hit != null) return hit;
        }
        return null;
    }

    private static boolean named(CharSequence s) {
        return s != null && LABELS.contains(s.toString().trim().toLowerCase(Locale.ROOT));
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { } // nothing is read in the background
    @Override public void onInterrupt() { }

    @Override public void onDestroy() {
        handler.removeCallbacks(look);
        if (live == this) live = null;
        super.onDestroy();
    }
}
