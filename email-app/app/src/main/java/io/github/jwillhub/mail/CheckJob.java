package io.github.jwillhub.mail;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import java.util.List;

/** Looks for new unread mail about every 15 minutes and posts one note per profile. */
public class CheckJob extends JobService {
    private static final int ID = 41;

    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (!App.notify(c)) { js.cancel(ID); return; }
        if (js.getPendingJob(ID) != null) return;
        js.schedule(new JobInfo.Builder(ID, new ComponentName(c, CheckJob.class))
                .setPeriodic(15 * 60 * 1000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build());
    }

    @Override public boolean onStartJob(JobParameters p) {
        new Thread(() -> { check(getApplicationContext()); jobFinished(p, false); }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }

    static void check(Context c) {
        if (!App.notify(c)) return;
        for (String id : Account.IDS) {
            Account a = Account.load(c, id);
            if (a == null) continue;
            try {
                Mail m = Mail.of(c, a);
                String key = "lastUid-" + id + "-" + a.email;
                long last = App.prefs(c).getLong(key, -1);
                if (last < 0) { App.prefs(c).edit().putLong(key, m.now(m::lastUid)).apply(); continue; }
                List<Msg> fresh = m.now(() -> m.newSince(last));
                long top = last;
                for (Msg x : fresh) top = Math.max(top, x.uid);
                long newest = m.now(m::lastUid);
                App.prefs(c).edit().putLong(key, Math.max(top, newest)).apply();
                if (!fresh.isEmpty()) post(c, a, fresh);
            } catch (Exception ignored) { }
        }
    }

    private static void post(Context c, Account a, List<Msg> fresh) {
        Intent open = new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_PROFILE, a.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, a.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(c, App.CHANNEL)
                .setSmallIcon(c.getResources().getIdentifier("ic_note", "drawable", c.getPackageName()))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setColor(Ui.ACCENT)
                .setSubText(a.label());
        Msg last = fresh.get(fresh.size() - 1);
        if (fresh.size() == 1) {
            b.setContentTitle(last.who()).setContentText(last.subject);
        } else {
            Notification.InboxStyle in = new Notification.InboxStyle();
            for (int i = fresh.size() - 1; i >= 0 && i >= fresh.size() - 6; i--) in.addLine(fresh.get(i).who() + "  " + fresh.get(i).subject);
            b.setContentTitle(fresh.size() + " new in " + a.label()).setContentText(last.who() + ": " + last.subject).setStyle(in);
        }
        c.getSystemService(NotificationManager.class).notify(a.id.hashCode(), b.build());
    }
}
