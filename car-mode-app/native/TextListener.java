package io.github.jwillhub.carmode;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// With "notification access" allowed, this sees new texts (so Car mode can read them out loud and reply)
// and which app is playing music (so the music card and the play/pause buttons work).
// Nothing is saved: texts are kept in memory only while the phone is on, at most 25.
public class TextListener extends NotificationListenerService {

    public static class Msg {
        public String id;       // our own id
        public String key;      // the notification's key
        public String app;      // package
        public String appName;
        public String sender;
        public String text;
        public long time;
        public Notification.Action reply;  // the app's own Reply action
        public RemoteInput replyInput;
    }

    static final List<Msg> unread = new ArrayList<>();
    static volatile boolean connected = false;
    static TextListener self;
    static MediaController controller;
    private static int counter = 0;

    private static final Set<String> MESSAGING = new HashSet<>(Arrays.asList(
            "com.samsung.android.messaging", "com.google.android.apps.messaging", "com.android.mms",
            "com.whatsapp", "com.facebook.orca", "org.telegram.messenger", "com.google.android.apps.googlevoice",
            "org.thoughtcrime.securesms", "com.discord", "com.snapchat.android", "com.instagram.android"));

    private MediaSessionManager msm;
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged = this::pickController;
    private final MediaController.Callback mediaCb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { pushMedia(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { pushMedia(); }
        @Override public void onSessionDestroyed() { pickController(null); }
    };

    @Override
    public void onListenerConnected() {
        connected = true;
        self = this;
        try {
            msm = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            ComponentName me = new ComponentName(this, TextListener.class);
            msm.addOnActiveSessionsChangedListener(sessionsChanged, me);
            pickController(msm.getActiveSessions(me));
        } catch (Exception ignored) {}
    }

    @Override
    public void onListenerDisconnected() {
        connected = false;
        try { if (msm != null) msm.removeOnActiveSessionsChangedListener(sessionsChanged); } catch (Exception ignored) {}
        if (controller != null) { try { controller.unregisterCallback(mediaCb); } catch (Exception ignored) {} }
        controller = null;
        self = null;
    }

    // the music app that's playing (or the most recent one)
    private void pickController(List<MediaController> list) {
        try {
            if (list == null && msm != null) list = msm.getActiveSessions(new ComponentName(this, TextListener.class));
        } catch (Exception ignored) {}
        MediaController best = null;
        if (list != null) {
            for (MediaController c : list) {
                PlaybackState s = c.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { best = c; break; }
            }
            if (best == null && !list.isEmpty()) best = list.get(0);
        }
        if (controller != null) { try { controller.unregisterCallback(mediaCb); } catch (Exception ignored) {} }
        controller = best;
        if (best != null) { try { best.registerCallback(mediaCb); } catch (Exception ignored) {} }
        pushMedia();
    }

    static void pushMedia() {
        CarPlugin p = CarPlugin.instance;
        if (p != null) p.emitMedia(mediaInfo());
    }

    static com.getcapacitor.JSObject mediaInfo() {
        com.getcapacitor.JSObject o = new com.getcapacitor.JSObject();
        MediaController c = controller;
        if (c == null) { o.put("has", false); return o; }
        o.put("has", true);
        o.put("app", c.getPackageName());
        MediaMetadata m = c.getMetadata();
        if (m != null) {
            CharSequence t = m.getText(MediaMetadata.METADATA_KEY_TITLE);
            CharSequence a = m.getText(MediaMetadata.METADATA_KEY_ARTIST);
            if (a == null) a = m.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
            o.put("title", t == null ? "" : t.toString());
            o.put("artist", a == null ? "" : a.toString());
        }
        PlaybackState s = c.getPlaybackState();
        o.put("playing", s != null && s.getState() == PlaybackState.STATE_PLAYING);
        return o;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try { handle(sbn); } catch (Exception ignored) {}
    }

    private void handle(StatusBarNotification sbn) {
        if (sbn == null || getPackageName().equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null) return;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        boolean isMsg = Notification.CATEGORY_MESSAGE.equals(n.category) || MESSAGING.contains(sbn.getPackageName());
        if (!isMsg) return;
        Bundle ex = n.extras;
        if (ex == null) return;

        String sender = null, text = null;
        // newest message in a conversation-style notification
        Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0) {
            Parcelable last = msgs[msgs.length - 1];
            if (last instanceof Bundle) {
                Bundle b = (Bundle) last;
                CharSequence t = b.getCharSequence("text");
                if (t != null) text = t.toString();
                CharSequence s = b.getCharSequence("sender");
                if (s != null) sender = s.toString();
                if (sender == null && Build.VERSION.SDK_INT >= 28) {
                    Object person = b.get("sender_person");
                    if (person instanceof android.app.Person) {
                        CharSequence pn = ((android.app.Person) person).getName();
                        if (pn != null) sender = pn.toString();
                    }
                }
            }
        }
        if (sender == null) {
            CharSequence conv = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
            CharSequence title = ex.getCharSequence(Notification.EXTRA_TITLE);
            sender = title != null ? title.toString() : (conv != null ? conv.toString() : null);
        }
        if (text == null) {
            CharSequence t = ex.getCharSequence(Notification.EXTRA_TEXT);
            if (t != null) text = t.toString();
        }
        if (text == null || text.trim().isEmpty() || sender == null) return;

        // the app's own reply button
        Notification.Action replyAction = null;
        RemoteInput replyInput = null;
        if (n.actions != null) {
            for (Notification.Action a : n.actions) {
                RemoteInput[] ri = a.getRemoteInputs();
                if (ri == null) continue;
                for (RemoteInput r : ri) {
                    if (r.getAllowFreeFormInput()) {
                        boolean semanticReply = Build.VERSION.SDK_INT >= 28 && a.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_REPLY;
                        if (replyAction == null || semanticReply) { replyAction = a; replyInput = r; }
                    }
                }
            }
        }

        synchronized (unread) {
            // the same conversation updated: skip if its newest message hasn't changed
            for (int i = unread.size() - 1; i >= 0; i--) {
                Msg m = unread.get(i);
                if (m.key.equals(sbn.getKey())) {
                    if (m.text.equals(text)) { m.reply = replyAction; m.replyInput = replyInput; return; }
                }
            }
            Msg m = new Msg();
            m.id = "t" + (++counter);
            m.key = sbn.getKey();
            m.app = sbn.getPackageName();
            m.appName = appLabel(sbn.getPackageName());
            m.sender = sender;
            m.text = text;
            m.time = sbn.getPostTime();
            m.reply = replyAction;
            m.replyInput = replyInput;
            unread.add(m);
            while (unread.size() > 25) unread.remove(0);
            CarPlugin p = CarPlugin.instance;
            if (p != null) p.emitText(m);
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        // read on the phone (or swiped away): no longer new
        if (sbn == null) return;
        synchronized (unread) {
            boolean changed = false;
            for (int i = unread.size() - 1; i >= 0; i--) {
                if (unread.get(i).key.equals(sbn.getKey())) { unread.remove(i); changed = true; }
            }
            CarPlugin p = CarPlugin.instance;
            if (changed && p != null) p.emitTextsChanged();
        }
    }

    private String appLabel(String pkg) {
        try {
            return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) { return pkg; }
    }

    // sends the reply through the messaging app's own Reply button
    static boolean sendReply(Context ctx, Msg m, String body) {
        if (m == null || m.reply == null || m.replyInput == null || m.reply.actionIntent == null) return false;
        try {
            Intent fill = new Intent();
            Bundle results = new Bundle();
            results.putCharSequence(m.replyInput.getResultKey(), body);
            RemoteInput.addResultsToIntent(new RemoteInput[]{m.replyInput}, fill, results);
            if (Build.VERSION.SDK_INT >= 28) RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT);
            m.reply.actionIntent.send(ctx, 0, fill);
            return true;
        } catch (PendingIntent.CanceledException e) {
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}
