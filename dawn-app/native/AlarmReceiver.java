package io.github.jwillhub.dawn;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.Arrays;
import java.util.List;

// Android calls this at the alarm's minute; it starts the ringing (sound, vibration and the alarm screen).
// It also handles "Turn off" on a snooze notification, and puts alarms back after a restart, a time change or an update.
public class AlarmReceiver extends BroadcastReceiver {
    static final String ACTION_CANCEL_SNOOZE = "io.github.jwillhub.dawn.CANCEL_SNOOZE";

    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (Scheduler.ACTION_FIRE.equals(a)) {
            String ids = intent.getStringExtra("ids");
            if (ids == null || ids.isEmpty()) { Scheduler.schedule(c); return; }
            Intent ring = new Intent(c, RingService.class).setAction(RingService.ACTION_RING)
                .putExtra("ids", ids).putExtra("when", intent.getLongExtra("when", System.currentTimeMillis()));
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(ring); else c.startService(ring);
            return;
        }
        if (ACTION_CANCEL_SNOOZE.equals(a)) {
            String ids = intent.getStringExtra("ids");
            if (ids != null) {
                List<String> list = Arrays.asList(ids.split(","));
                AlarmStore.dismiss(c, list);
            }
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.cancel(RingService.NOTE_SNOOZE);
            Scheduler.schedule(c);
            return;
        }
        // BOOT_COMPLETED, TIME_SET, TIMEZONE_CHANGED, MY_PACKAGE_REPLACED, exact-alarm permission changed
        Scheduler.schedule(c);
    }
}
