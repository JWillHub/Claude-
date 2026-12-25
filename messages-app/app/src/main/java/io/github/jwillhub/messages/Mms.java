package io.github.jwillhub.messages;

import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Telephony;
import android.util.Log;

import com.google.android.mms.pdu_alt.GenericPdu;
import com.google.android.mms.pdu_alt.NotificationInd;
import com.google.android.mms.pdu_alt.PduHeaders;
import com.google.android.mms.pdu_alt.PduParser;
import com.google.android.mms.pdu_alt.PduPersister;
import com.google.android.mms.pdu_alt.RetrieveConf;

import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Picture and group messages coming in: the carrier sends a short notice, then we fetch the message itself. */
final class Mms {
    private static final Set<Long> DOWNLOADING = Collections.synchronizedSet(new HashSet<>());

    static boolean downloading(long id) { return DOWNLOADING.contains(id); }

    /** a notice (WAP push) arrived */
    static void onPush(Context c, byte[] data, int sub) {
        if (data == null) return;
        GenericPdu pdu = new PduParser(data, true).parse();
        if (!(pdu instanceof NotificationInd)) return; // delivery and read reports are ignored
        NotificationInd ni = (NotificationInd) pdu;
        if (ni.getContentLocation() == null) return;
        if (seenBefore(c, ni)) return;
        Uri row;
        try {
            row = PduPersister.getPduPersister(c).persist(ni, Telephony.Mms.Inbox.CONTENT_URI, true, true, null, sub);
        } catch (Exception e) { Log.e(Sender.TAG, "notice", e); return; }
        if (row == null) return;
        download(c, row, new String(ni.getContentLocation()), sub);
    }

    private static boolean seenBefore(Context c, NotificationInd ni) {
        byte[] tid = ni.getTransactionId();
        if (tid == null) return false;
        String key = new String(tid);
        android.content.SharedPreferences p = c.getSharedPreferences("mms_seen", Context.MODE_PRIVATE);
        if (p.contains(key)) return true;
        p.edit().putLong(key, System.currentTimeMillis()).apply();
        if (p.getAll().size() > 300) p.edit().clear().putLong(key, System.currentTimeMillis()).apply();
        return false;
    }

    static void download(Context c, Uri noticeRow, String location, int sub) {
        long id = ContentUris.parseId(noticeRow);
        DOWNLOADING.add(id);
        File f = PduFiles.file(c, "dl_" + id + "_" + System.currentTimeMillis() + ".pdu");
        Intent in = new Intent(Sender.MMS_DOWNLOADED, noticeRow, c, ResultReceiver.class);
        in.putExtra("file", f.getName()); in.putExtra("sub", sub);
        PendingIntent pi = PendingIntent.getBroadcast(c, Sender.nextRequest(), in, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            Sender.manager(c, sub).downloadMultimediaMessage(c, location, PduFiles.uri(f), null, pi);
        } catch (Exception e) { Log.e(Sender.TAG, "download", e); DOWNLOADING.remove(id); }
    }

    /** "tap to try again" on a picture message that didn't come through */
    static void downloadAgain(Context c, long id) {
        Uri row = ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, id);
        Sender.WORK.execute(() -> {
            try {
                GenericPdu p = PduPersister.getPduPersister(c).load(row);
                if (p instanceof NotificationInd && ((NotificationInd) p).getContentLocation() != null)
                    download(c, row, new String(((NotificationInd) p).getContentLocation()), Sender.subId());
            } catch (Exception e) { Log.e(Sender.TAG, "again", e); }
        });
    }

    /** the phone finished fetching; save it and tell the person */
    static void onDownloaded(Context c, Uri noticeRow, String fileName, int sub, boolean ok) {
        long id = ContentUris.parseId(noticeRow);
        File f = PduFiles.file(c, fileName);
        try {
            if (!ok || !f.exists() || f.length() == 0) return;
            byte[] data = Files.readAllBytes(f.toPath());
            GenericPdu pdu = new PduParser(data, true).parse();
            if (!(pdu instanceof RetrieveConf)) return;
            RetrieveConf rc = (RetrieveConf) pdu;
            if (rc.getRetrieveStatus() != 0 && rc.getRetrieveStatus() != PduHeaders.RETRIEVE_STATUS_OK) return;
            PduPersister pp = PduPersister.getPduPersister(c);
            Uri row;
            try { row = pp.persist(rc, Telephony.Mms.Inbox.CONTENT_URI, true, true, null, sub); }
            catch (SecurityException e) { row = pp.persist(rc, Telephony.Mms.Inbox.CONTENT_URI, true, false, null, sub); }
            if (row == null) return;
            ContentValues v = new ContentValues();
            v.put("date", System.currentTimeMillis() / 1000L); v.put("read", 0); v.put("seen", 0);
            c.getContentResolver().update(row, v, null, null);
            c.getContentResolver().delete(noticeRow, null, null);
            long thread = threadOf(c, row);
            if (thread > 0) Notify.show(c, thread);
        } catch (Exception e) {
            Log.e(Sender.TAG, "save mms", e);
        } finally {
            DOWNLOADING.remove(id);
            f.delete();
            c.getContentResolver().notifyChange(Uri.parse("content://mms-sms/"), null);
        }
    }

    static long threadOf(Context c, Uri row) {
        try (android.database.Cursor q = c.getContentResolver().query(row, new String[]{"thread_id"}, null, null, null)) {
            if (q != null && q.moveToFirst()) return q.getLong(0);
        } catch (Exception ignored) { }
        return -1;
    }
}
