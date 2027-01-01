package io.github.jwillhub.mail;

import android.content.Context;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Microsoft sign-in for Outlook, using the "device code" way: the app shows a short code, Josh opens
 * Microsoft's own sign-in page, types the code and signs in there. The app never sees his Microsoft password.
 * It keeps only a refresh token (encrypted) and asks Microsoft for a fresh access token when it needs one.
 */
final class Ms {
    private static final String BASE = "https://login.microsoftonline.com/common/oauth2/v2.0/";
    static final String SCOPES = "offline_access openid email profile https://outlook.office.com/IMAP.AccessAsUser.All https://outlook.office.com/SMTP.Send";

    static final class Device {
        String deviceCode, userCode, url;
        int interval = 5;
        long expiresAt;
    }

    static final class Pending extends Exception { Pending() { super("waiting"); } }

    static Device start(String clientId) throws Exception {
        JSONObject j = post("devicecode", "client_id=" + enc(clientId) + "&scope=" + enc(SCOPES));
        Device d = new Device();
        d.deviceCode = j.getString("device_code");
        d.userCode = j.getString("user_code");
        d.url = j.optString("verification_uri", "https://microsoft.com/devicelogin");
        d.interval = Math.max(2, j.optInt("interval", 5));
        d.expiresAt = System.currentTimeMillis() + j.optInt("expires_in", 900) * 1000L;
        return d;
    }

    /** one check for whether sign-in finished; returns {email, refresh token} or throws Pending */
    static String[] poll(Context c, String clientId, Device d) throws Exception {
        JSONObject j = post("token", "grant_type=" + enc("urn:ietf:params:oauth:grant-type:device_code")
                + "&client_id=" + enc(clientId) + "&device_code=" + enc(d.deviceCode));
        String err = j.optString("error");
        if ("authorization_pending".equals(err) || "slow_down".equals(err)) throw new Pending();
        if (!err.isEmpty()) throw new Exception(friendly(j));
        String email = "";
        try {
            String[] parts = j.getString("id_token").split("\\.");
            JSONObject claims = new JSONObject(new String(Base64.decode(parts[1], Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING), StandardCharsets.UTF_8));
            email = claims.optString("email", claims.optString("preferred_username"));
        } catch (Exception ignored) { }
        remember(j);
        return new String[]{email, j.getString("refresh_token")};
    }

    private static String token;
    private static long tokenUntil;

    /** a working access token for the Outlook profile, refreshing it (and saving any new refresh token) when needed */
    static synchronized String accessToken(Context c, Account a) throws Exception {
        if (token != null && System.currentTimeMillis() < tokenUntil - 60_000) return token;
        String id = App.outlookClientId(c);
        JSONObject j = post("token", "grant_type=refresh_token&client_id=" + enc(id) + "&refresh_token=" + enc(a.secret) + "&scope=" + enc(SCOPES));
        if (!j.optString("error").isEmpty()) throw new Exception("Outlook needs you to sign in again. " + friendly(j));
        remember(j);
        String r = j.optString("refresh_token");
        if (!r.isEmpty() && !r.equals(a.secret)) { a.secret = r; a.save(c); }
        return token;
    }

    static synchronized void forget() { token = null; tokenUntil = 0; }

    private static void remember(JSONObject j) throws Exception {
        token = j.getString("access_token");
        tokenUntil = System.currentTimeMillis() + j.optInt("expires_in", 3600) * 1000L;
    }

    private static String friendly(JSONObject j) {
        String d = j.optString("error_description", j.optString("error"));
        int cut = d.indexOf("\r\n");
        if (cut > 0) d = d.substring(0, cut);
        if (d.contains("AADSTS50020") || d.contains("AADSTS65001") || d.contains("AADSTS90094") || d.contains("admin"))
            d = "Your organization has to approve this app first. " + d;
        return d;
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private static JSONObject post(String path, String body) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(BASE + path).openConnection();
        h.setRequestMethod("POST");
        h.setConnectTimeout(20000);
        h.setReadTimeout(20000);
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream o = h.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        int code = h.getResponseCode();
        InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        if (in != null) { byte[] buf = new byte[4096]; int n; while ((n = in.read(buf)) > 0) b.write(buf, 0, n); in.close(); }
        String s = b.toString("UTF-8");
        try { return new JSONObject(s); } catch (Exception e) { throw new Exception("Microsoft sign-in answered with an error (" + code + ")"); }
    }
}
