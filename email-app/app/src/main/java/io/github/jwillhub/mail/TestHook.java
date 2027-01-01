package io.github.jwillhub.mail;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * For the emulator test only: points a profile at the pretend mail server the test starts on the build machine.
 * The manifest guards it with the DUMP permission, which only the adb shell has, so no app on the phone can use it.
 */
public class TestHook extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Account a = new Account();
        a.id = Account.OUTLOOK.equals(i.getStringExtra("id")) ? Account.OUTLOOK : Account.GMAIL;
        a.email = i.getStringExtra("email");
        a.secret = i.getStringExtra("pass");
        a.imapHost = i.getStringExtra("host");
        a.smtpHost = a.imapHost;
        a.imapPort = i.getIntExtra("imap", 3143);
        a.smtpPort = i.getIntExtra("smtp", 3025);
        a.imapSsl = false; a.smtpSsl = false; a.smtpStartTls = false;
        a.save(c);
        Mail.drop(a.id);
        Cache.clear(c, a.id);
        App.prefs(c).edit().putBoolean("askedNotify", true).apply();
        setResultCode(1);
    }
}
