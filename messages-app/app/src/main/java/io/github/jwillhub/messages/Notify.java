package io.github.jwillhub.messages;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Icon;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One notification per chat, with Reply and Mark as read right on it. */
final class Notify {
    static final String CHANNEL = "texts", REPLY_KEY = "reply";
    static volatile long showing = -1; // the chat open on screen right now

    static void channel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Texts", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("New texts and picture messages");
        ch.enableVibration(true);
        ch.setShowBadge(true);
        nm.createNotificationChannel(ch);
    }

    static void show(Context c, long thread) {
        if (!Extras.muted(c, thread)) Extras.archive(c, thread, false); // a new text brings an archived chat back
        if (!Prefs.notify(c) || Extras.muted(c, thread)) return;
        if (showing == thread) { c.getContentResolver().notifyChange(android.net.Uri.parse("content://mms-sms/"), null); return; }
        channel(c);
        List<Data.Msg> unread = Data.unreadIn(c, thread);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (unread.isEmpty()) { nm.cancel((int) thread); return; }
        List<String> addrs = Data.threadAddresses(c, thread);
        String title = Data.title(c, addrs);
        Theme t = Theme.load(c);
        Person me = new Person.Builder().setName("You").setKey("me").build();
        Notification.MessagingStyle style = new Notification.MessagingStyle(me);
        boolean group = addrs.size() > 1;
        if (group) { style.setGroupConversation(true); style.setConversationTitle(title); }
        Map<String, Person> people = new HashMap<>();
        boolean previews = Prefs.preview(c);
        for (Data.Msg m : unread) {
            String who = m.from != null ? m.from : (addrs.isEmpty() ? "" : addrs.get(0));
            Person p = people.get(who);
            if (p == null) {
                String n = Data.name(c, who);
                p = new Person.Builder().setName(n).setKey(who).setIcon(Icon.createWithBitmap(avatar(c, n, t, who))).build();
                people.put(who, p);
            }
            String body = previews ? Data.preview(m) : "New text";
            if (body.isEmpty()) body = "New text";
            style.addMessage(new Notification.MessagingStyle.Message(body, m.date, p));
        }
        Intent open = new Intent(c, ChatActivity.class).putExtra("thread", thread).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap = PendingIntent.getActivity(c, (int) thread, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent reply = new Intent(NotifyActionReceiver.REPLY, null, c, NotifyActionReceiver.class).putExtra("thread", thread);
        PendingIntent replyPi = PendingIntent.getBroadcast(c, (int) thread * 2 + 1, reply, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        RemoteInput ri = new RemoteInput.Builder(REPLY_KEY).setLabel("Say it...").build();
        Notification.Action replyAction = new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_note), "Reply", replyPi)
                .addRemoteInput(ri).setAllowGeneratedReplies(true).setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).build();

        Intent read = new Intent(NotifyActionReceiver.READ, null, c, NotifyActionReceiver.class).putExtra("thread", thread);
        PendingIntent readPi = PendingIntent.getBroadcast(c, (int) thread * 2, read, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Action readAction = new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_note), "Mark as read", readPi)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).setContextual(false).build();

        Notification.Action copyAction = null;
        String code = Extras.code(unread.get(unread.size() - 1).body);
        if (code != null) {
            Intent cp = new Intent(NotifyActionReceiver.COPY, null, c, NotifyActionReceiver.class).putExtra("thread", thread).putExtra("code", code);
            PendingIntent cpi = PendingIntent.getBroadcast(c, (int) thread * 2 + 7919, cp, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            copyAction = new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_note), "Copy code " + code, cpi).build();
        }

        Notification.Builder nb = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_note)
                .setColor(t.bg)
                .setStyle(style)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setShowWhen(true)
                .setWhen(unread.get(unread.size() - 1).date)
                .setNumber(unread.size())
                .addAction(replyAction)
                .addAction(readAction);
        if (copyAction != null) nb.addAction(copyAction);
        Notification n = nb.build();
        try { nm.notify((int) thread, n); } catch (SecurityException ignored) { }
    }

    static void cancel(Context c, long thread) { c.getSystemService(NotificationManager.class).cancel((int) thread); }

    static Bitmap avatar(Context c, String name, Theme t, String key) {
        int s = Ui.dp(c, 48);
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int fill = Ui.personColor(t, key);
        p.setColor(fill); cv.drawCircle(s / 2f, s / 2f, s / 2f, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Ui.dp(c, 2.5f)); p.setColor(t.ink);
        cv.drawCircle(s / 2f, s / 2f, s / 2f - Ui.dp(c, 1.3f), p);
        p.setStyle(Paint.Style.FILL); p.setColor(t.textOn(fill)); p.setTypeface(Ui.headline(c)); p.setTextSize(s * 0.5f);
        p.setTextAlign(Paint.Align.CENTER);
        String l = Ui.initial(name);
        Rect r = new Rect(); p.getTextBounds(l, 0, l.length(), r);
        cv.drawText(l, s / 2f, s / 2f + r.height() / 2f, p);
        return b;
    }
}
