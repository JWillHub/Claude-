package io.github.jwillhub.tiles;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// With notification access on, counts each app's notifications for the dots on tiles. Nothing is read or saved.
public class BadgeListener extends NotificationListenerService {
    static final Map<String, Integer> counts = new ConcurrentHashMap<>();
    static volatile boolean connected = false;

    @Override public void onListenerConnected() { connected = true; recount(); }
    @Override public void onListenerDisconnected() { connected = false; }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { recount(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { recount(); }

    private void recount() {
        Map<String, Integer> m = new HashMap<>();
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification s : all) {
                if (!s.isClearable()) continue;
                Notification n = s.getNotification();
                if (n != null && (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                Integer v = m.get(s.getPackageName());
                m.put(s.getPackageName(), v == null ? 1 : v + 1);
            }
        } catch (Exception ignored) {}
        counts.clear();
        counts.putAll(m);
        LauncherPlugin p = LauncherPlugin.instance;
        if (p != null) p.sendBadges();
    }
}
