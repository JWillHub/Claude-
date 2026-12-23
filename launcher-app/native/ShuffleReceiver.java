package io.github.jwillhub.tiles;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.io.File;
import java.util.Calendar;
import java.util.List;

// "New picture every day": once a day (about 4 AM) it sets the next of your saved wallpaper picks.
public class ShuffleReceiver extends BroadcastReceiver {
    static final String PREFS = "tiles";

    @Override
    public void onReceive(Context context, Intent intent) {
        final PendingResult done = goAsync();
        final Context c = context.getApplicationContext();
        new Thread(() -> {
            try { next(c); } catch (Exception ignored) {}
            finally { done.finish(); }
        }).start();
    }

    static void next(Context c) throws Exception {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!p.getBoolean("shuffle", false)) return;
        List<File> picks = Wall.picks(c);
        if (picks.size() < 2) return;
        int i = (p.getInt("shuffleIdx", 0) + 1) % picks.size();
        p.edit().putInt("shuffleIdx", i).apply();
        Wall.apply(c, picks.get(i).getAbsolutePath(), 0, p.getString("shuffleWhich", "both"), p.getInt("shuffleBlur", 0));
    }

    static void arm(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            Intent i = new Intent(c, ShuffleReceiver.class);
            PendingIntent pi = PendingIntent.getBroadcast(c, 7, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            am.cancel(pi);
            if (!c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("shuffle", false)) return;
            Calendar t = Calendar.getInstance();
            t.set(Calendar.HOUR_OF_DAY, 4); t.set(Calendar.MINUTE, 0); t.set(Calendar.SECOND, 0);
            if (t.getTimeInMillis() <= System.currentTimeMillis()) t.add(Calendar.DAY_OF_YEAR, 1);
            am.setInexactRepeating(AlarmManager.RTC, t.getTimeInMillis(), AlarmManager.INTERVAL_DAY, pi);
        } catch (Exception ignored) {}
    }
}
