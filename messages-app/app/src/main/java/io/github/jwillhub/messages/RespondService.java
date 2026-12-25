package io.github.jwillhub.messages;

import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.IBinder;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;

/** "Reply with a text" when you decline a call. Android needs the default texting app to offer it. */
public final class RespondService extends Service {
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent in, int flags, int id) {
        if (in != null && "android.intent.action.RESPOND_VIA_MESSAGE".equals(in.getAction())) {
            String text = in.getStringExtra(Intent.EXTRA_TEXT);
            List<String> to = recipients(in.getData());
            if (!TextUtils.isEmpty(text) && !to.isEmpty()) Sender.send(this, to, text, null);
        }
        stopSelf(id);
        return START_NOT_STICKY;
    }

    static List<String> recipients(Uri u) {
        List<String> out = new ArrayList<>();
        if (u == null) return out;
        String s = u.getSchemeSpecificPart();
        if (s == null) return out;
        int q = s.indexOf('?'); if (q >= 0) s = s.substring(0, q);
        for (String a : s.split("[,;]")) { a = a.trim(); if (!a.isEmpty() && !out.contains(a)) out.add(a); }
        return out;
    }
}
