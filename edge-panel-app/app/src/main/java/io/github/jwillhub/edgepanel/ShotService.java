package io.github.jwillhub.edgepanel;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/** Only takes a screenshot when the Screenshot tool is tapped. Reads nothing on the screen. */
public class ShotService extends AccessibilityService {
    static ShotService self;
    @Override protected void onServiceConnected() { self = this; }
    @Override public boolean onUnbind(android.content.Intent i) { self = null; return super.onUnbind(i); }
    @Override public void onDestroy() { self = null; super.onDestroy(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }
    static boolean take() { return self != null && self.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT); }
}
