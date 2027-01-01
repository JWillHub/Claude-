package io.github.jwillhub.messages;

import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Telephony;
import android.telephony.SmsManager;
import android.telephony.SubscriptionManager;
import android.util.Log;

import com.google.android.mms.ContentType;
import com.google.android.mms.pdu_alt.CharacterSets;
import com.google.android.mms.pdu_alt.EncodedStringValue;
import com.google.android.mms.pdu_alt.PduBody;
import com.google.android.mms.pdu_alt.PduComposer;
import com.google.android.mms.pdu_alt.PduHeaders;
import com.google.android.mms.pdu_alt.PduPart;
import com.google.android.mms.pdu_alt.PduPersister;
import com.google.android.mms.pdu_alt.SendReq;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Sends texts. One person and no picture goes as a plain text (SMS); a group or a picture goes as MMS. */
final class Sender {
    static final String TAG = "Comic";
    static final String SMS_SENT = "io.github.jwillhub.messages.SMS_SENT", MMS_SENT = "io.github.jwillhub.messages.MMS_SENT",
            MMS_DOWNLOADED = "io.github.jwillhub.messages.MMS_DOWNLOADED";
    static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static int request = (int) (System.currentTimeMillis() & 0xFFFF);

    static synchronized int nextRequest() { return ++request; }

    static int subId() {
        int s = SubscriptionManager.getDefaultSmsSubscriptionId();
        return s;
    }

    static SmsManager manager(Context c, int sub) {
        SmsManager m = c.getSystemService(SmsManager.class);
        if (sub != SubscriptionManager.INVALID_SUBSCRIPTION_ID && m != null) m = m.createForSubscriptionId(sub);
        return m;
    }

    /** sends on a background thread; picture may be null */
    static void send(Context ctx, List<String> to, String text, Uri picture) {
        Context c = ctx.getApplicationContext();
        WORK.execute(() -> {
            try {
                if (to.size() == 1 && picture == null) sendSms(c, to.get(0), text);
                else sendMms(c, to, text, picture);
            } catch (Throwable e) { Log.e(TAG, "send failed", e); }
        });
    }

    static void sendSms(Context c, String to, String text) {
        int sub = subId();
        long thread = Data.threadFor(c, java.util.Collections.singletonList(to));
        ContentValues v = new ContentValues();
        v.put("address", to); v.put("body", text); v.put("date", System.currentTimeMillis());
        v.put("read", 1); v.put("seen", 1); v.put("type", 4); v.put("thread_id", thread);
        if (sub >= 0) v.put("sub_id", sub);
        Uri row = c.getContentResolver().insert(Uri.parse("content://sms/outbox"), v);
        SmsManager m = manager(c, sub);
        ArrayList<String> parts = m.divideMessage(text);
        ArrayList<PendingIntent> sent = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            Intent in = new Intent(SMS_SENT, row, c, ResultReceiver.class);
            in.putExtra("last", i == parts.size() - 1);
            sent.add(PendingIntent.getBroadcast(c, nextRequest(), in, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        }
        try {
            if (parts.size() > 1) m.sendMultipartTextMessage(to, null, parts, sent, null);
            else m.sendTextMessage(to, null, text, sent.get(0), null);
        } catch (Exception e) {
            Log.e(TAG, "sms", e);
            markSms(c, row, 5);
        }
    }

    static void markSms(Context c, Uri row, int type) {
        if (row == null) return;
        ContentValues v = new ContentValues(); v.put("type", type);
        try { c.getContentResolver().update(row, v, null, null); } catch (Exception ignored) { }
    }

    /** carrier limit for one picture message, a bit under it to leave room for the words */
    static int maxBytes(Context c) {
        int max = 0;
        try { Bundle b = manager(c, subId()).getCarrierConfigValues(); max = b.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE, 0); } catch (Exception ignored) { }
        if (max <= 0) max = 600 * 1024;
        return Math.min(max, 1024 * 1024) - 12 * 1024;
    }

    static byte[] shrink(Context c, Uri picture, int maxBytes) throws Exception {
        Bitmap bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(), picture), (d, info, src) -> {
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            float s = Math.min(1f, 1600f / Math.max(w, h));
            d.setTargetSize(Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)));
            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
        int q = 88;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (true) {
            out.reset();
            bm.compress(Bitmap.CompressFormat.JPEG, q, out);
            if (out.size() <= maxBytes) break;
            if (q > 40) q -= 12;
            else {
                Bitmap smaller = Bitmap.createScaledBitmap(bm, Math.max(1, bm.getWidth() * 3 / 4), Math.max(1, bm.getHeight() * 3 / 4), true);
                bm.recycle(); bm = smaller; q = 80;
            }
        }
        bm.recycle();
        return out.toByteArray();
    }

    static void sendMms(Context c, List<String> people, String text, Uri picture) throws Exception {
        int sub = subId();
        // never text yourself as part of a group, and write every number the way the carrier's picture-message
        // server needs it: digits only, like +19135551234. A number saved as "(913) 555-1234" isn't recognized
        // as a phone number there, so the message is accepted but never reaches anyone.
        List<String> to = new ArrayList<>();
        for (String a : Data.withoutMe(c, people)) { String n = dialable(a); if (!to.contains(n)) to.add(n); }
        SendReq req = new SendReq();
        req.setTo(EncodedStringValue.encodeStrings(to.toArray(new String[0])));
        req.setDate(System.currentTimeMillis() / 1000L);
        req.setMessageClass(PduHeaders.MESSAGE_CLASS_PERSONAL_STR.getBytes());
        req.setExpiry(7 * 24 * 3600);
        req.setPriority(PduHeaders.PRIORITY_NORMAL);
        req.setDeliveryReport(PduHeaders.VALUE_NO);
        req.setReadReport(PduHeaders.VALUE_NO);

        PduBody body = new PduBody();
        StringBuilder smil = new StringBuilder("<smil><head><layout><root-layout/>");
        smil.append("<region id=\"Image\" fit=\"meet\" top=\"0\" left=\"0\" height=\"80%\" width=\"100%\"/>");
        smil.append("<region id=\"Text\" top=\"80%\" left=\"0\" height=\"20%\" width=\"100%\"/></layout></head><body><par dur=\"5000ms\">");
        long size = 0;
        List<PduPart> parts = new ArrayList<>();
        if (picture != null) {
            byte[] jpg = shrink(c, picture, maxBytes(c) - (text == null ? 0 : text.length() * 2));
            PduPart p = new PduPart();
            p.setContentType(ContentType.IMAGE_JPEG.getBytes());
            p.setName("image_0.jpg".getBytes()); p.setFilename("image_0.jpg".getBytes());
            p.setContentLocation("image_0.jpg".getBytes()); p.setContentId("<image_0>".getBytes());
            p.setData(jpg); size += jpg.length;
            parts.add(p);
            smil.append("<img src=\"image_0.jpg\" region=\"Image\"/>");
        }
        if (text != null && !text.isEmpty()) {
            PduPart p = new PduPart();
            p.setCharset(CharacterSets.UTF_8);
            p.setContentType(ContentType.TEXT_PLAIN.getBytes());
            p.setName("text_0.txt".getBytes()); p.setFilename("text_0.txt".getBytes());
            p.setContentLocation("text_0.txt".getBytes()); p.setContentId("<text_0>".getBytes());
            byte[] t = text.getBytes(StandardCharsets.UTF_8);
            p.setData(t); size += t.length;
            parts.add(p);
            smil.append("<text src=\"text_0.txt\" region=\"Text\"/>");
        }
        smil.append("</par></body></smil>");
        PduPart sp = new PduPart();
        sp.setContentType(ContentType.APP_SMIL.getBytes());
        sp.setContentId("<smil>".getBytes()); sp.setContentLocation("smil.xml".getBytes());
        sp.setData(smil.toString().getBytes(StandardCharsets.UTF_8));
        body.addPart(sp);
        for (PduPart p : parts) body.addPart(p);
        req.setBody(body);
        req.setMessageSize(size);

        Uri row = PduPersister.getPduPersister(c).persist(req, Telephony.Mms.Outbox.CONTENT_URI, true, true, null, sub);
        ContentValues v = new ContentValues(); v.put("read", 1); v.put("seen", 1);
        if (row != null) c.getContentResolver().update(row, v, null, null);

        byte[] pdu = new PduComposer(c, req).make();
        File f = PduFiles.file(c, "send_" + System.currentTimeMillis() + ".pdu");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(pdu); }
        Intent in = new Intent(MMS_SENT, row, c, ResultReceiver.class);
        in.putExtra("file", f.getName());
        PendingIntent pi = PendingIntent.getBroadcast(c, nextRequest(), in, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            manager(c, sub).sendMultimediaMessage(c, PduFiles.uri(f), null, null, pi);
        } catch (Exception e) {
            Log.e(TAG, "mms", e);
            markMms(c, row, false);
        }
    }

    static String dialable(String a) {
        if (a == null) return "";
        String t = a.trim();
        if (t.contains("@")) return t; // an email address stays as it is
        String digits = android.telephony.PhoneNumberUtils.stripSeparators(t);
        if (digits == null || digits.isEmpty()) return t;
        String e164 = null;
        try { e164 = android.telephony.PhoneNumberUtils.formatNumberToE164(digits, country()); } catch (Exception ignored) { }
        if (e164 != null && !e164.isEmpty()) return e164;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) { char ch = digits.charAt(i); if (Character.isDigit(ch) || (ch == '+' && b.length() == 0)) b.append(ch); }
        return b.length() > 0 ? b.toString() : t;
    }

    private static String country() {
        String cc = java.util.Locale.getDefault().getCountry();
        return cc == null || cc.isEmpty() ? "US" : cc;
    }

    static void markMms(Context c, Uri row, boolean ok) {
        if (row == null) return;
        ContentValues v = new ContentValues();
        v.put("msg_box", ok ? Telephony.Mms.MESSAGE_BOX_SENT : Telephony.Mms.MESSAGE_BOX_FAILED);
        try { c.getContentResolver().update(row, v, null, null); } catch (Exception ignored) { }
    }

    /** tries a failed text again */
    static void retry(Context c, Data.Msg m, long thread) {
        List<String> to = Data.threadAddresses(c, thread);
        if (to.isEmpty()) return;
        Data.deleteMessage(c, m);
        Uri pic = m.pictures.isEmpty() ? null : m.pictures.get(0);
        if (pic != null) {
            // copy the picture out first; deleting the old message removes its file
            try {
                byte[] b = shrink(c, pic, maxBytes(c));
                File f = PduFiles.file(c, "retry_" + System.currentTimeMillis() + ".jpg");
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
                pic = Uri.fromFile(f);
            } catch (Exception e) { pic = null; }
        }
        send(c, to, m.body, pic);
    }
}
