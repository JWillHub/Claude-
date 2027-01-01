package io.github.jwillhub.mail;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;

public class App extends Application {
    static final String CHANNEL = "new-mail";

    @Override public void onCreate() {
        super.onCreate();
        NotificationChannel ch = new NotificationChannel(CHANNEL, "New mail", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("A note when new mail comes into Gmail or Outlook");
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        CheckJob.schedule(this);
        mailTypes();
    }

    /**
     * Android strips the file that tells the mail library how to read each part of a message,
     * so it's set here in code. Without it multi-part mail (HTML, attachments) can't be opened.
     */
    static void mailTypes() {
        javax.activation.MailcapCommandMap mc = new javax.activation.MailcapCommandMap();
        mc.addMailcap("text/html;; x-java-content-handler=com.sun.mail.handlers.text_html");
        mc.addMailcap("text/xml;; x-java-content-handler=com.sun.mail.handlers.text_xml");
        mc.addMailcap("text/plain;; x-java-content-handler=com.sun.mail.handlers.text_plain");
        mc.addMailcap("multipart/*;; x-java-content-handler=com.sun.mail.handlers.multipart_mixed; x-java-fallback-entry=true");
        mc.addMailcap("message/rfc822;; x-java-content-handler=com.sun.mail.handlers.message_rfc822");
        javax.activation.CommandMap.setDefaultCommandMap(mc);
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    /** the Microsoft app (client) ID Josh registers once, needed before Outlook can sign in */
    static String outlookClientId(Context c) { return prefs(c).getString("msClientId", BuildInfo.MS_CLIENT_ID).trim(); }
    static void setOutlookClientId(Context c, String id) { prefs(c).edit().putString("msClientId", id.trim()).apply(); }

    static boolean notify(Context c) { return prefs(c).getBoolean("notify", true); }
    static void setNotify(Context c, boolean on) { prefs(c).edit().putBoolean("notify", on).apply(); CheckJob.schedule(c); }

    static String lastProfile(Context c) { return prefs(c).getString("profile", Account.GMAIL); }
    static void setLastProfile(Context c, String id) { prefs(c).edit().putString("profile", id).apply(); }
}
