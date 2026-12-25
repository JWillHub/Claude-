package io.github.jwillhub.messages;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telephony.SubscriptionManager;

/** The carrier's notice that a picture or group message is waiting. */
public final class MmsPushReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent in) {
        byte[] data = in.getByteArrayExtra("data");
        int sub = in.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, in.getIntExtra("subscription", Sender.subId()));
        PendingResult pr = goAsync();
        Sender.WORK.execute(() -> {
            try { Mms.onPush(c, data, sub); }
            catch (Exception e) { android.util.Log.e(Sender.TAG, "push", e); }
            finally { pr.finish(); }
        });
    }
}
