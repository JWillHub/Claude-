package io.github.jwillhub.mail;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * One profile: "g" is the Gmail profile and "o" the Outlook profile. They never mix.
 * The app password or Microsoft sign-in token is kept encrypted with a key that never leaves the phone's keystore.
 */
final class Account {
    static final String GMAIL = "g", OUTLOOK = "o";
    static final String[] IDS = {GMAIL, OUTLOOK};

    String id;
    String email = "", name = "";
    String imapHost, smtpHost;
    int imapPort, smtpPort;
    boolean imapSsl = true, smtpSsl = false, smtpStartTls = false, oauth = false;
    /** app password (Gmail) or Microsoft refresh token (Outlook), in the clear only in memory */
    String secret = "";

    static String label(String id) { return GMAIL.equals(id) ? "Gmail" : "Outlook"; }
    String label() { return label(id); }

    static Account gmail(String email, String appPassword) {
        Account a = new Account();
        a.id = GMAIL; a.email = email.trim(); a.secret = appPassword.replace(" ", "");
        a.imapHost = "imap.gmail.com"; a.imapPort = 993; a.imapSsl = true;
        a.smtpHost = "smtp.gmail.com"; a.smtpPort = 465; a.smtpSsl = true;
        return a;
    }

    static Account outlook(String email, String refreshToken) {
        Account a = new Account();
        a.id = OUTLOOK; a.email = email.trim(); a.secret = refreshToken; a.oauth = true;
        a.imapHost = "outlook.office365.com"; a.imapPort = 993; a.imapSsl = true;
        String d = a.email.toLowerCase();
        boolean personal = d.endsWith("@outlook.com") || d.endsWith("@hotmail.com") || d.endsWith("@live.com") || d.endsWith("@msn.com")
                || d.contains("@outlook.") || d.contains("@hotmail.") || d.contains("@live.");
        a.smtpHost = personal ? "smtp-mail.outlook.com" : "smtp.office365.com";
        a.smtpPort = 587; a.smtpStartTls = true;
        return a;
    }

    // ---- saving ----

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("accounts", Context.MODE_PRIVATE); }

    static Account load(Context c, String id) {
        String s = prefs(c).getString(id, null);
        if (s == null) return null;
        try {
            JSONObject j = new JSONObject(s);
            Account a = new Account();
            a.id = id;
            a.email = j.optString("email");
            a.name = j.optString("name");
            a.imapHost = j.getString("imapHost"); a.imapPort = j.getInt("imapPort"); a.imapSsl = j.optBoolean("imapSsl", true);
            a.smtpHost = j.getString("smtpHost"); a.smtpPort = j.getInt("smtpPort");
            a.smtpSsl = j.optBoolean("smtpSsl"); a.smtpStartTls = j.optBoolean("smtpStartTls");
            a.oauth = j.optBoolean("oauth");
            a.secret = decrypt(j.optString("secret"));
            return a;
        } catch (Exception e) {
            return null;
        }
    }

    void save(Context c) {
        try {
            JSONObject j = new JSONObject();
            j.put("email", email); j.put("name", name);
            j.put("imapHost", imapHost); j.put("imapPort", imapPort); j.put("imapSsl", imapSsl);
            j.put("smtpHost", smtpHost); j.put("smtpPort", smtpPort); j.put("smtpSsl", smtpSsl); j.put("smtpStartTls", smtpStartTls);
            j.put("oauth", oauth);
            j.put("secret", encrypt(secret));
            prefs(c).edit().putString(id, j.toString()).apply();
        } catch (Exception e) {
            throw new RuntimeException("Couldn't save the account on this phone", e);
        }
    }

    static void remove(Context c, String id) {
        prefs(c).edit().remove(id).apply();
        Cache.clear(c, id);
    }

    // ---- keystore ----

    private static final String KEY = "glassmail.secret";

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY)) return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY, null)).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return g.generateKey();
    }

    static String encrypt(String plain) throws Exception {
        if (plain == null || plain.isEmpty()) return "";
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = ci.getIV();
        byte[] ct = ci.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] out = new byte[1 + iv.length + ct.length];
        out[0] = (byte) iv.length;
        System.arraycopy(iv, 0, out, 1, iv.length);
        System.arraycopy(ct, 0, out, 1 + iv.length, ct.length);
        return Base64.encodeToString(out, Base64.NO_WRAP);
    }

    static String decrypt(String enc) throws Exception {
        if (enc == null || enc.isEmpty()) return "";
        byte[] in = Base64.decode(enc, Base64.NO_WRAP);
        int n = in[0];
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, in, 1, n));
        return new String(ci.doFinal(in, 1 + n, in.length - 1 - n), StandardCharsets.UTF_8);
    }
}
