package io.github.jwillhub.messages;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/** Hears back from the phone after a text was sent or a picture message was fetched. */
public final class ResultReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent in) {
        String a = in.getAction();
        int code = getResultCode();
        Uri row = in.getData();
        PendingResult pr = goAsync();
        Sender.WORK.execute(() -> {
            try {
                if (Sender.SMS_SENT.equals(a)) {
                    if (code != Activity.RESULT_OK) Sender.markSms(c, row, 5);
                    else if (in.getBooleanExtra("last", true)) {
                        // only move to Sent if no earlier part already failed
                        try (android.database.Cursor q = c.getContentResolver().query(row, new String[]{"type"}, null, null, null)) {
                            if (q != null && q.moveToFirst() && q.getInt(0) != 5) Sender.markSms(c, row, 2);
                        } catch (Exception ignored) { }
                    }
                } else if (Sender.MMS_SENT.equals(a)) {
                    Sender.markMms(c, row, code == Activity.RESULT_OK);
                    String f = in.getStringExtra("file");
                    if (f != null) PduFiles.file(c, f).delete();
                } else if (Sender.MMS_DOWNLOADED.equals(a)) {
                    Mms.onDownloaded(c, row, in.getStringExtra("file"), in.getIntExtra("sub", Sender.subId()), code == Activity.RESULT_OK);
                }
                c.getContentResolver().notifyChange(Uri.parse("content://mms-sms/"), null);
            } finally { pr.finish(); }
        });
    }
}
