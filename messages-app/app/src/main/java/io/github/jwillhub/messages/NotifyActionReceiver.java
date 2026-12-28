package io.github.jwillhub.messages;

import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import java.util.List;

/** Reply and Mark as read, straight from the notification. */
public final class NotifyActionReceiver extends BroadcastReceiver {
    static final String REPLY = "io.github.jwillhub.messages.REPLY", READ = "io.github.jwillhub.messages.READ", COPY = "io.github.jwillhub.messages.COPY";

    @Override public void onReceive(Context c, Intent in) {
        long thread = in.getLongExtra("thread", -1);
        if (thread < 0) return;
        if (COPY.equals(in.getAction())) {
            String code = in.getStringExtra("code");
            if (code != null) { Extras.copyCode(c, code); android.widget.Toast.makeText(c, "Code copied", android.widget.Toast.LENGTH_SHORT).show(); }
            return;
        }
        PendingResult pr = goAsync();
        Sender.WORK.execute(() -> {
            try {
                if (REPLY.equals(in.getAction())) {
                    Bundle b = RemoteInput.getResultsFromIntent(in);
                    CharSequence text = b == null ? null : b.getCharSequence(Notify.REPLY_KEY);
                    if (text != null && text.toString().trim().length() > 0) {
                        List<String> to = Data.threadAddresses(c, thread);
                        if (!to.isEmpty()) {
                            if (to.size() == 1) Sender.sendSms(c, to.get(0), text.toString().trim());
                            else Sender.sendMms(c, to, text.toString().trim(), null);
                        }
                    }
                }
                Data.markRead(c, thread);
                Notify.cancel(c, thread);
                c.getContentResolver().notifyChange(android.net.Uri.parse("content://mms-sms/"), null);
            } catch (Exception e) {
                android.util.Log.e(Sender.TAG, "action", e);
            } finally { pr.finish(); }
        });
    }
}
