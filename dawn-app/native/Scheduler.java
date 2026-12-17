package io.github.jwillhub.dawn;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

// Hands Android the one next alarm as a real "alarm clock" alarm (setAlarmClock): it rings on the minute even in
// deep sleep or battery saver, and shows the little alarm icon in the status bar. Called after every change.
public final class Scheduler {
    private Scheduler() {}
    static final String ACTION_FIRE = "io.github.jwillhub.dawn.FIRE";
    static final String CH_RING = "ring2", CH_INFO = "info", CH_CALM = "calm";

    static PendingIntent fireIntent(Context c, long when, String ids) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(ACTION_FIRE);
        if (ids != null) { i.putExtra("ids", ids); i.putExtra("when", when); }
        return PendingIntent.getBroadcast(c, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void schedule(Context c) {
        c = c.getApplicationContext();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        AlarmStore.Next n = AlarmStore.next(c, System.currentTimeMillis());
        if (n.time == 0) {
            am.cancel(fireIntent(c, 0, null));
        } else {
            List<String> ids = new ArrayList<>();
            for (JSONObject o : n.alarms) ids.add(o.optString("id"));
            PendingIntent fire = fireIntent(c, n.time, String.join(",", ids));
            Intent show = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent showPi = PendingIntent.getActivity(c, 2, show, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            try {
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(n.time, showPi), fire);
            } catch (SecurityException noExact) {
                // exact alarms not allowed (the app shows how to turn them on); ring as close to on time as Android lets us
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n.time, fire);
            }
        }
        DawnWidget.refresh(c);
    }

    static boolean canExact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am.canScheduleExactAlarms();
    }

    static void channels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel ring = new NotificationChannel(CH_RING, "Ringing alarms", NotificationManager.IMPORTANCE_HIGH);
        ring.setDescription("The alarm screen while an alarm rings");
        ring.setSound(null, null);          // the app plays the alarm sound itself, on the alarm volume
        ring.enableVibration(false);
        ring.setBypassDnd(true);
        ring.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ring);
        NotificationChannel info = new NotificationChannel(CH_INFO, "Snoozes and missed alarms", NotificationManager.IMPORTANCE_LOW);
        info.setDescription("Shows a snoozed alarm with a button to turn it off, and alarms nobody stopped");
        nm.createNotificationChannel(info);
        NotificationChannel calm = new NotificationChannel(CH_CALM, "Calming sounds", NotificationManager.IMPORTANCE_LOW);
        calm.setDescription("Shows the calming sound that's playing, with a Stop button");
        calm.setShowBadge(false);
        nm.createNotificationChannel(calm);
    }
}
