package io.github.jwillhub.messages;

import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Telephony;
import android.telephony.SmsMessage;
import android.telephony.SubscriptionManager;

import java.util.Collections;

/** A text arrived. As the default texting app we save it ourselves, then notify. */
public final class SmsReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent in) {
        if (!Telephony.Sms.Intents.SMS_DELIVER_ACTION.equals(in.getAction())) return;
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(in);
        if (parts == null || parts.length == 0 || parts[0] == null) return;
        int sub = in.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, in.getIntExtra("subscription", -1));
        PendingResult pr = goAsync();
        Sender.WORK.execute(() -> {
            try {
                StringBuilder body = new StringBuilder();
                for (SmsMessage p : parts) if (p != null && p.getDisplayMessageBody() != null) body.append(p.getDisplayMessageBody());
                SmsMessage first = parts[0];
                String from = first.getDisplayOriginatingAddress();
                long thread = Data.threadFor(c, Collections.singletonList(from));
                ContentValues v = new ContentValues();
                v.put("address", from); v.put("body", body.toString());
                v.put("date", System.currentTimeMillis()); v.put("date_sent", first.getTimestampMillis());
                v.put("read", 0); v.put("seen", 0); v.put("type", 1); v.put("thread_id", thread);
                v.put("protocol", first.getProtocolIdentifier()); v.put("reply_path_present", first.isReplyPathPresent() ? 1 : 0);
                if (first.getServiceCenterAddress() != null) v.put("service_center", first.getServiceCenterAddress());
                if (sub >= 0) v.put("sub_id", sub);
                c.getContentResolver().insert(Uri.parse("content://sms/inbox"), v);
                Notify.show(c, thread);
            } catch (Exception e) {
                android.util.Log.e(Sender.TAG, "incoming", e);
            } finally { pr.finish(); }
        });
    }
}
