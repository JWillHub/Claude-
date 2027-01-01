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
                    // the carrier's server answers even when it refuses the message: only call it sent if it said OK
                    boolean ok = code == Activity.RESULT_OK;
                    byte[] reply = in.getByteArrayExtra(android.telephony.SmsManager.EXTRA_MMS_DATA);
                    if (ok && reply != null && reply.length > 0) {
                        try {
                            com.google.android.mms.pdu_alt.GenericPdu g = new com.google.android.mms.pdu_alt.PduParser(reply, true).parse();
                            if (g instanceof com.google.android.mms.pdu_alt.SendConf) {
                                com.google.android.mms.pdu_alt.SendConf sc = (com.google.android.mms.pdu_alt.SendConf) g;
                                if (sc.getResponseStatus() != com.google.android.mms.pdu_alt.PduHeaders.RESPONSE_STATUS_OK) {
                                    ok = false;
                                    android.util.Log.e(Sender.TAG, "carrier refused picture message, status " + sc.getResponseStatus());
                                } else if (sc.getMessageId() != null && row != null) {
                                    android.content.ContentValues v = new android.content.ContentValues();
                                    v.put("m_id", new String(sc.getMessageId()));
                                    try { c.getContentResolver().update(row, v, null, null); } catch (Exception ignored) { }
                                }
                            }
                        } catch (Exception e) { android.util.Log.e(Sender.TAG, "send reply", e); }
                    }
                    if (!ok) android.util.Log.e(Sender.TAG, "picture message failed, code " + code);
                    Sender.markMms(c, row, ok);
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
