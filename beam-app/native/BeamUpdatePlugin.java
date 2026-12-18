package io.github.jwillhub.beam;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

// RCUpdate.install({ url }) downloads the new APK into the app's cache and opens Android's installer.
// The first time, Android needs "Install unknown apps" allowed for this app: then it opens that setting instead.
@CapacitorPlugin(name = "BeamUpdate")
public class BeamUpdatePlugin extends Plugin {

    // Light mode: dark status/navigation bar icons on a light page, light icons on a dark page
    @PluginMethod
    public void setBars(PluginCall call) {
        final boolean light = Boolean.TRUE.equals(call.getBoolean("light", false));
        getActivity().runOnUiThread(() -> {
            try {
                android.view.Window w = getActivity().getWindow();
                androidx.core.view.WindowInsetsControllerCompat c = new androidx.core.view.WindowInsetsControllerCompat(w, w.getDecorView());
                c.setAppearanceLightStatusBars(light);
                c.setAppearanceLightNavigationBars(light);
                w.getDecorView().setBackgroundColor(light ? 0xFFFFFFFF : 0xFF000000);
            } catch (Exception ignored) {}
        });
        call.resolve();
    }

    // Backup route: open the download link in the phone's browser
    @PluginMethod
    public void openInBrowser(PluginCall call) {
        String url = call.getString("url");
        if (url == null) { call.reject("No address"); return; }
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(i);
        call.resolve();
    }

    @PluginMethod
    public void install(PluginCall call) {
        String url = call.getString("url");
        if (url == null || url.isEmpty()) { call.reject("No download address"); return; }
        if (Build.VERSION.SDK_INT >= 26 && !getContext().getPackageManager().canRequestPackageInstalls()) {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getContext().getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            JSObject r = new JSObject();
            r.put("needsPermission", true);
            call.resolve(r);
            return;
        }
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                File dir = new File(getContext().getCacheDir(), "updates");
                if (!dir.exists() && !dir.mkdirs()) throw new IOException("can't make the download folder");
                File apk = new File(dir, "beam.apk");
                long total = -1, got = 0;
                int lastPct = -1;
                // A slow or dropped connection used to end the update. Now it picks up where it stopped, up to 8 times.
                // Each try starts from the release address again, because GitHub's file link expires after a few minutes.
                IOException last = null;
                for (int attempt = 0; attempt < 8; attempt++) {
                    if (attempt > 0) { try { Thread.sleep(Math.min(8000, 1500L * attempt)); } catch (InterruptedException ie) { break; } }
                    try {
                        URL u = new URL(url);
                        int code = 0;
                        for (int hop = 0; ; hop++) {   // GitHub redirects to its file host
                            if (hop >= 6) throw new IOException("too many redirects");
                            c = (HttpURLConnection) u.openConnection();
                            c.setInstanceFollowRedirects(false);
                            c.setConnectTimeout(20000);
                            c.setReadTimeout(60000);
                            c.setRequestProperty("User-Agent", "Beam-Android");
                            c.setRequestProperty("Accept", "application/octet-stream");
                            c.setRequestProperty("Accept-Encoding", "identity");
                            if (got > 0) c.setRequestProperty("Range", "bytes=" + got + "-");
                            code = c.getResponseCode();
                            if (code >= 300 && code < 400) { u = new URL(u, c.getHeaderField("Location")); c.disconnect(); c = null; continue; }
                            break;
                        }
                        boolean append;
                        if (code == 206 && got > 0) {
                            append = true;
                            String cr = c.getHeaderField("Content-Range");   // "bytes 1000-1999/2000"
                            int slash = cr == null ? -1 : cr.lastIndexOf('/');
                            if (slash > 0) { try { total = Long.parseLong(cr.substring(slash + 1).trim()); } catch (NumberFormatException ignored) {} }
                            else if (c.getContentLengthLong() > 0) total = got + c.getContentLengthLong();
                        } else if (code == 200) {
                            append = false; got = 0;   // the server sent the whole file again
                            total = c.getContentLengthLong();
                        } else if (code == 416 && total > 0 && got >= total) {
                            last = null; break;   // already have all of it
                        } else {
                            throw new IOException("HTTP " + code);
                        }
                        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(apk, append)) {
                            byte[] buf = new byte[65536];
                            int n;
                            while ((n = in.read(buf)) > 0) {
                                out.write(buf, 0, n);
                                got += n;
                                int pct = total > 0 ? (int) (got * 100 / total) : -1;
                                if (pct != lastPct) {   // tell the page how far along the download is
                                    lastPct = pct;
                                    JSObject p = new JSObject();
                                    p.put("pct", pct);
                                    p.put("mb", Math.round(got / 104857.6) / 10.0);
                                    notifyListeners("progress", p);
                                }
                            }
                        }
                        if (total > 0 && got < total) throw new IOException("download was cut off");
                        last = null;
                        break;
                    } catch (IOException e) {
                        last = e;
                    } finally {
                        if (c != null) { c.disconnect(); c = null; }
                    }
                }
                if (last != null) throw last;
                if (got == 0) throw new IOException("nothing was downloaded");
                Uri uri = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".updates", apk);
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(uri, "application/vnd.android.package-archive");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
                JSObject r = new JSObject();
                r.put("started", true);
                call.resolve(r);
            } catch (Exception e) {
                call.reject("Download failed: " + e.getClass().getSimpleName() + (e.getMessage() != null ? " — " + e.getMessage() : ""));
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }
}
