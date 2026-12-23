package io.github.jwillhub.edgepanel;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Brings the handle back after the phone restarts or the app updates. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(i.getAction());
        if (boot && !Prefs.boot(c)) return;
        EdgeService.start(c);
    }
}
