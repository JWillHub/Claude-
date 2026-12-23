package io.github.jwillhub.beam;

import android.content.Context;
import android.content.Intent;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.util.Base64;
import android.view.HapticFeedbackConstants;
import android.view.View;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.ActivityCallback;
import androidx.activity.result.ActivityResult;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.speech.RecognizerIntent;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import org.json.JSONObject;

// Beam's link to the TVs on the home Wi-Fi.
// Roku: plain HTTP on port 8060 (Roku's External Control Protocol).
// VIZIO: HTTPS on port 7345 (or 9000) with the TV's own self-signed certificate, so that certificate is accepted,
// but only for addresses on the home network (10.x, 172.16-31.x, 192.168.x), never for the internet.
// Cast: opens a Cast app (Lumen's TV screen) on a TV with Chromecast built in, over port 8009.
@CapacitorPlugin(name = "TvNet")
public class TvNetPlugin extends Plugin {

    static volatile boolean volumeKeys = true;
    private final ExecutorService pool = Executors.newCachedThreadPool();

    // ---------- requests ----------

    static boolean isLocal(String host) {
        try {
            InetAddress a = InetAddress.getByName(host);
            return a.isSiteLocalAddress() || a.isLinkLocalAddress();
        } catch (Exception e) { return false; }
    }

    private static SSLContext trustAll() throws Exception {
        TrustManager[] tm = new TrustManager[]{ new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] c, String a) {}
            public void checkServerTrusted(X509Certificate[] c, String a) {}
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        }};
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, tm, new java.security.SecureRandom());
        return ctx;
    }

    static class Resp { int status; byte[] body; String type; }

    static Resp http(String url, String method, Map<String, String> headers, String body, int timeout) throws Exception {
        URL u = new URL(url);
        if (!isLocal(u.getHost())) throw new IOException("Only TVs on the home network");
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        if (c instanceof HttpsURLConnection) {
            HttpsURLConnection s = (HttpsURLConnection) c;
            s.setSSLSocketFactory(trustAll().getSocketFactory());
            s.setHostnameVerifier((h, ss) -> true);
        }
        try {
            c.setConnectTimeout(timeout);
            c.setReadTimeout(timeout);
            c.setUseCaches(false);
            c.setRequestMethod(method);
            if (headers != null) for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
            if (body != null && !"GET".equals(method)) {
                c.setDoOutput(true);
                byte[] b = body.getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(b.length);
                try (OutputStream o = c.getOutputStream()) { o.write(b); }
            } else if ("POST".equals(method)) {
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(0);
                c.getOutputStream().close();
            }
            Resp r = new Resp();
            r.status = c.getResponseCode();
            r.type = c.getContentType();
            InputStream in = r.status >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 4_000_000) break; }
                in.close();
            }
            r.body = bo.toByteArray();
            return r;
        } finally { c.disconnect(); }
    }

    @PluginMethod
    public void request(PluginCall call) {
        final String url = call.getString("url");
        final String method = call.getString("method", "GET");
        final String body = call.getString("body");
        final int timeout = call.getInt("timeout", 4000);
        final boolean binary = Boolean.TRUE.equals(call.getBoolean("binary", false));
        final Map<String, String> headers = new LinkedHashMap<>();
        JSObject h = call.getObject("headers");
        if (h != null) { Iterator<String> it = h.keys(); while (it.hasNext()) { String k = it.next(); headers.put(k, h.optString(k)); } }
        if (url == null) { call.reject("No address"); return; }
        pool.execute(() -> {
            try {
                Resp r = http(url, method, headers, body, timeout);
                JSObject o = new JSObject();
                o.put("status", r.status);
                o.put("type", r.type);
                if (binary) o.put("base64", Base64.encodeToString(r.body, Base64.NO_WRAP));
                else o.put("body", new String(r.body, StandardCharsets.UTF_8));
                call.resolve(o);
            } catch (Exception e) {
                call.reject(e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : ""));
            }
        });
    }

    // ---------- finding the TVs ----------

    private static String header(String resp, String name) {
        Matcher m = Pattern.compile("(?im)^" + name + "\\s*:\\s*(.*)$").matcher(resp);
        return m.find() ? m.group(1).trim() : "";
    }

    private static String tag(String xml, String t) {
        Matcher m = Pattern.compile("<" + t + ">([^<]*)</" + t + ">", Pattern.CASE_INSENSITIVE).matcher(xml);
        return m.find() ? m.group(1).trim() : "";
    }

    private static String unesc(String s) {
        return s.replace("&amp;", "&").replace("&apos;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">");
    }

    // Every IPv4 address the phone has on Wi-Fi, with its network size
    private static List<int[]> localNets() {
        List<int[]> out = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> e = NetworkInterface.getNetworkInterfaces();
            for (NetworkInterface ni : Collections.list(e)) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String n = ni.getName().toLowerCase(Locale.US);
                if (n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("tun") || n.startsWith("dummy")) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress a = ia.getAddress();
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    byte[] b = a.getAddress();
                    int ip = ((b[0] & 255) << 24) | ((b[1] & 255) << 16) | ((b[2] & 255) << 8) | (b[3] & 255);
                    out.add(new int[]{ ip, Math.max(ia.getNetworkPrefixLength(), 22) });
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    private static String ipStr(int ip) {
        return ((ip >>> 24) & 255) + "." + ((ip >>> 16) & 255) + "." + ((ip >>> 8) & 255) + "." + (ip & 255);
    }

    private static boolean portOpen(String ip, int port, int ms) {
        try (Socket s = new Socket()) { s.connect(new InetSocketAddress(ip, port), ms); return true; }
        catch (Exception e) { return false; }
    }

    private final Map<String, JSObject> found = new ConcurrentHashMap<>();

    private void identifyRoku(String ip) {
        if (found.containsKey(ip)) return;
        try {
            Resp r = http("http://" + ip + ":8060/query/device-info", "GET", null, null, 2500);
            if (r.status != 200) return;
            String x = new String(r.body, StandardCharsets.UTF_8);
            if (!x.contains("<device-info")) return;
            JSObject o = new JSObject();
            o.put("kind", "roku");
            o.put("ip", ip);
            o.put("port", 8060);
            String name = unesc(tag(x, "user-device-name"));
            if (name.isEmpty()) name = unesc(tag(x, "friendly-device-name"));
            o.put("name", name);
            o.put("model", unesc(tag(x, "friendly-model-name")).isEmpty() ? unesc(tag(x, "model-name")) : unesc(tag(x, "friendly-model-name")));
            o.put("isTv", "true".equals(tag(x, "is-tv")));
            o.put("id", unesc(tag(x, "serial-number")));
            found.put(ip, o);
        } catch (Exception ignored) {}
    }

    private void identifyVizio(String ip) {
        if (found.containsKey(ip)) return;
        for (int port : new int[]{ 7345, 9000 }) {
            try {
                Resp r = http("https://" + ip + ":" + port + "/state/device/deviceinfo", "GET", null, null, 2500);
                String x = new String(r.body, StandardCharsets.UTF_8);
                if (!x.contains("STATUS") && !x.contains("ITEMS")) continue;
                JSObject o = new JSObject();
                o.put("kind", "vizio");
                o.put("ip", ip);
                o.put("port", port);
                String model = "", name = "";
                try {
                    JSONObject j = new JSONObject(x);
                    JSONObject v = j.getJSONArray("ITEMS").getJSONObject(0).getJSONObject("VALUE");
                    model = v.optString("MODEL_NAME", "");
                    name = v.optString("NAME", "");
                    if (name.isEmpty()) name = v.optString("FRIENDLY_NAME", "");
                } catch (Exception ignored) {}
                o.put("model", model);
                o.put("name", name);
                found.put(ip, o);
                return;
            } catch (Exception ignored) {}
        }
    }

    private void ssdp(long untilMs) {
        WifiManager wm = (WifiManager) getContext().getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        WifiManager.MulticastLock lock = wm != null ? wm.createMulticastLock("beam") : null;
        try (DatagramSocket s = new DatagramSocket()) {
            if (lock != null) { lock.setReferenceCounted(false); lock.acquire(); }
            s.setSoTimeout(400);
            InetAddress grp = InetAddress.getByName("239.255.255.250");
            String[] sts = { "roku:ecp", "urn:dial-multiscreen-org:service:dial:1", "urn:schemas-upnp-org:device:MediaRenderer:1" };
            for (int round = 0; round < 2; round++) {
                for (String st : sts) {
                    String m = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + st + "\r\n\r\n";
                    byte[] b = m.getBytes(StandardCharsets.US_ASCII);
                    s.send(new DatagramPacket(b, b.length, grp, 1900));
                }
                Thread.sleep(120);
            }
            byte[] buf = new byte[4096];
            while (System.currentTimeMillis() < untilMs) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try { s.receive(p); } catch (SocketTimeoutException t) { continue; }
                final String ip = p.getAddress().getHostAddress();
                final String resp = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                final String st = header(resp, "ST"), usn = header(resp, "USN"), server = header(resp, "SERVER");
                if (st.contains("roku") || usn.toLowerCase(Locale.US).contains("roku")) pool.execute(() -> identifyRoku(ip));
                else if (!found.containsKey(ip)) pool.execute(() -> identifyVizio(ip));
            }
        } catch (Exception ignored) {
        } finally { if (lock != null) try { lock.release(); } catch (Exception ignored) {} }
    }

    private void nsd(String type, long untilMs) {
        final NsdManager nm = (NsdManager) getContext().getSystemService(Context.NSD_SERVICE);
        if (nm == null) return;
        final List<NsdServiceInfo> seen = Collections.synchronizedList(new ArrayList<>());
        NsdManager.DiscoveryListener l = new NsdManager.DiscoveryListener() {
            public void onStartDiscoveryFailed(String t, int e) {}
            public void onStopDiscoveryFailed(String t, int e) {}
            public void onDiscoveryStarted(String t) {}
            public void onDiscoveryStopped(String t) {}
            public void onServiceFound(NsdServiceInfo i) { seen.add(i); }
            public void onServiceLost(NsdServiceInfo i) {}
        };
        try {
            nm.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l);
            Thread.sleep(Math.max(500, untilMs - System.currentTimeMillis() - 1500));
        } catch (Exception ignored) {
        } finally { try { nm.stopServiceDiscovery(l); } catch (Exception ignored) {} }
        for (NsdServiceInfo i : new ArrayList<>(seen)) {
            if (System.currentTimeMillis() > untilMs) break;
            final Object done = new Object();
            final String[] ip = { null };
            try {
                nm.resolveService(i, new NsdManager.ResolveListener() {
                    public void onResolveFailed(NsdServiceInfo s, int e) { synchronized (done) { done.notifyAll(); } }
                    public void onServiceResolved(NsdServiceInfo s) {
                        if (s.getHost() instanceof Inet4Address) ip[0] = s.getHost().getHostAddress();
                        synchronized (done) { done.notifyAll(); }
                    }
                });
                synchronized (done) { done.wait(1200); }
            } catch (Exception ignored) {}
            if (ip[0] != null) { final String a = ip[0]; pool.execute(() -> identifyVizio(a)); }
        }
    }

    // A quick knock on every address on the home network for the two TV ports, in case the TVs don't answer the shouts above
    private void sweep(long untilMs) {
        ExecutorService p = Executors.newFixedThreadPool(48);
        for (int[] net : localNets()) {
            int prefix = net[1], mask = prefix == 0 ? 0 : (-1 << (32 - prefix));
            int base = net[0] & mask, count = Math.min(1 << (32 - prefix), 1024);
            for (int k = 1; k < count - 1; k++) {
                final String ip = ipStr(base + k);
                if (base + k == net[0]) continue;
                p.execute(() -> {
                    if (System.currentTimeMillis() > untilMs || found.containsKey(ip)) return;
                    if (portOpen(ip, 8060, 350)) identifyRoku(ip);
                    else if (portOpen(ip, 7345, 350) || portOpen(ip, 9000, 250)) identifyVizio(ip);
                });
            }
        }
        p.shutdown();
        try { p.awaitTermination(Math.max(0, untilMs - System.currentTimeMillis()), TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) {}
        p.shutdownNow();
    }

    @PluginMethod
    public void discover(PluginCall call) {
        final int secs = Math.max(3, Math.min(15, call.getInt("seconds", 6)));
        found.clear();
        pool.execute(() -> {
            final long until = System.currentTimeMillis() + secs * 1000L;
            Thread a = new Thread(() -> ssdp(until - 1000));
            Thread b = new Thread(() -> nsd("_viziocast._tcp.", until - 500));
            Thread c = new Thread(() -> sweep(until - 500));
            a.start(); b.start(); c.start();
            try { a.join(); b.join(); c.join(); } catch (InterruptedException ignored) {}
            try { Thread.sleep(Math.max(0, until - System.currentTimeMillis())); } catch (InterruptedException ignored) {}
            JSArray arr = new JSArray();
            for (JSObject o : found.values()) arr.put(o);
            JSObject r = new JSObject();
            r.put("tvs", arr);
            JSArray mine = new JSArray();
            for (int[] n : localNets()) mine.put(ipStr(n[0]));
            r.put("phone", mine);
            call.resolve(r);
        });
    }

    @PluginMethod
    public void identify(PluginCall call) {
        final String ip = call.getString("ip", "").trim();
        if (ip.isEmpty() || !isLocal(ip)) { call.reject("That isn't a home network address"); return; }
        pool.execute(() -> {
            found.remove(ip);
            identifyRoku(ip);
            if (!found.containsKey(ip)) identifyVizio(ip);
            JSObject o = found.get(ip);
            if (o == null) { call.reject("No Roku or VIZIO answered at " + ip); return; }
            call.resolve(o);
        });
    }

    // ---------- Cast: open an app (Lumen's TV screen) on a TV with Chromecast built in ----------

    private static void varint(ByteArrayOutputStream o, long v) {
        while ((v & ~0x7FL) != 0) { o.write((int) ((v & 0x7F) | 0x80)); v >>>= 7; }
        o.write((int) v);
    }

    private static void field(ByteArrayOutputStream o, int num, String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        o.write((num << 3) | 2); varint(o, b.length); o.write(b, 0, b.length);
    }

    private static void castSend(OutputStream out, String dest, String ns, String json) throws IOException {
        ByteArrayOutputStream m = new ByteArrayOutputStream();
        m.write(0x08); m.write(0x00);              // protocol version CASTV2_1_0
        field(m, 2, "sender-beam");
        field(m, 3, dest);
        field(m, 4, ns);
        m.write(0x28); m.write(0x00);              // payload type STRING
        field(m, 6, json);
        byte[] b = m.toByteArray();
        out.write(new byte[]{ (byte) (b.length >>> 24), (byte) (b.length >>> 16), (byte) (b.length >>> 8), (byte) b.length });
        out.write(b);
        out.flush();
    }

    // Reads one message and returns { namespace, payload }
    private static String[] castRead(DataInputStream in) throws IOException {
        int len = in.readInt();
        if (len < 0 || len > 1_000_000) throw new IOException("bad message");
        byte[] b = new byte[len];
        in.readFully(b);
        String ns = "", payload = "";
        int i = 0;
        while (i < b.length) {
            int key = 0, shift = 0;
            while (true) { int x = b[i++] & 255; key |= (x & 0x7F) << shift; if ((x & 0x80) == 0) break; shift += 7; }
            int num = key >>> 3, wt = key & 7;
            if (wt == 0) { while ((b[i++] & 0x80) != 0) {} }
            else if (wt == 2) {
                int l = 0; shift = 0;
                while (true) { int x = b[i++] & 255; l |= (x & 0x7F) << shift; if ((x & 0x80) == 0) break; shift += 7; }
                String s = new String(b, i, l, StandardCharsets.UTF_8);
                if (num == 4) ns = s; else if (num == 6) payload = s;
                i += l;
            } else break;
        }
        return new String[]{ ns, payload };
    }

    @PluginMethod
    public void castLaunch(PluginCall call) {
        final String ip = call.getString("ip", "");
        final String appId = call.getString("appId", "");
        if (!isLocal(ip) || !appId.matches("[A-Za-z0-9]{1,16}")) { call.reject("Bad TV or app"); return; }
        pool.execute(() -> {
            try (SSLSocket s = (SSLSocket) trustAll().getSocketFactory().createSocket()) {
                s.connect(new InetSocketAddress(ip, 8009), 3000);
                s.setSoTimeout(9000);
                s.startHandshake();
                OutputStream out = s.getOutputStream();
                DataInputStream in = new DataInputStream(s.getInputStream());
                castSend(out, "receiver-0", "urn:x-cast:com.google.cast.tp.connection", "{\"type\":\"CONNECT\"}");
                castSend(out, "receiver-0", "urn:x-cast:com.google.cast.receiver", "{\"type\":\"LAUNCH\",\"appId\":\"" + appId + "\",\"requestId\":1}");
                long until = System.currentTimeMillis() + 9000;
                String result = "sent";
                while (System.currentTimeMillis() < until) {
                    String[] m = castRead(in);
                    if (m[0].endsWith("heartbeat") && m[1].contains("PING")) {
                        castSend(out, "receiver-0", "urn:x-cast:com.google.cast.tp.heartbeat", "{\"type\":\"PONG\"}");
                        continue;
                    }
                    if (m[1].contains("LAUNCH_ERROR") || m[1].contains("INVALID_REQUEST")) { result = "error"; break; }
                    if (m[1].contains("RECEIVER_STATUS") && m[1].contains(appId)) { result = "open"; break; }
                }
                try { castSend(out, "receiver-0", "urn:x-cast:com.google.cast.tp.connection", "{\"type\":\"CLOSE\"}"); } catch (Exception ignored) {}
                JSObject o = new JSObject();
                o.put("result", result);
                if ("error".equals(result)) call.reject("The TV wouldn't open it"); else call.resolve(o);
            } catch (Exception e) {
                call.reject(e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : ""));
            }
        });
    }

    // ---------- the phone side ----------

    @PluginMethod
    public void openApp(PluginCall call) {
        String pkg = call.getString("pkg", "");
        Intent i = getContext().getPackageManager().getLaunchIntentForPackage(pkg);
        JSObject o = new JSObject();
        if (i == null) { o.put("opened", false); call.resolve(o); return; }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(i);
        o.put("opened", true);
        call.resolve(o);
    }

    // Voice search: Android's own speech box turns what's said into words, which the app then sends to the TV
    @PluginMethod
    public void listen(PluginCall call) {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH);
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, call.getString("prompt", "Say what to search for"));
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        try {
            startActivityForResult(call, i, "listenDone");
        } catch (Exception e) {
            call.reject("no-speech");
        }
    }

    @ActivityCallback
    private void listenDone(PluginCall call, ActivityResult result) {
        if (call == null) return;
        JSObject o = new JSObject();
        String text = "";
        try {
            if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                ArrayList<String> r = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (r != null && !r.isEmpty()) text = r.get(0);
            }
        } catch (Exception ignored) {}
        o.put("text", text);
        call.resolve(o);
    }

    // The icon of an app installed on this phone, as a PNG, so the remote can show real logos.
    // Takes a list of package names and answers with the first one that's installed.
    @PluginMethod
    public void appIcon(PluginCall call) {
        final JSArray pkgs = call.getArray("pkgs", new JSArray());
        pool.execute(() -> {
            JSObject o = new JSObject();
            try {
                android.content.pm.PackageManager pm = getContext().getPackageManager();
                for (int n = 0; n < pkgs.length(); n++) {
                    String pkg = pkgs.getString(n);
                    Drawable d;
                    try { d = pm.getApplicationIcon(pkg); } catch (Exception e) { continue; }
                    int size = 144;
                    Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                    Canvas c = new Canvas(b);
                    d.setBounds(0, 0, size, size);
                    d.draw(c);
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    b.compress(Bitmap.CompressFormat.PNG, 100, bos);
                    o.put("pkg", pkg);
                    o.put("base64", Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP));
                    break;
                }
            } catch (Exception ignored) {}
            call.resolve(o);
        });
    }

    @PluginMethod
    public void haptic(PluginCall call) {
        final boolean strong = Boolean.TRUE.equals(call.getBoolean("strong", false));
        getActivity().runOnUiThread(() -> {
            try {
                View v = getActivity().getWindow().getDecorView();
                v.performHapticFeedback(strong ? HapticFeedbackConstants.LONG_PRESS : HapticFeedbackConstants.KEYBOARD_TAP);
            } catch (Exception ignored) {}
        });
        call.resolve();
    }

    @PluginMethod
    public void setVolumeKeys(PluginCall call) {
        volumeKeys = Boolean.TRUE.equals(call.getBoolean("on", true));
        call.resolve();
    }

    // Light mode: dark status/navigation bar icons on a light page
    @PluginMethod
    public void setBars(PluginCall call) {
        final boolean light = Boolean.TRUE.equals(call.getBoolean("light", false));
        getActivity().runOnUiThread(() -> {
            try {
                android.view.Window w = getActivity().getWindow();
                androidx.core.view.WindowInsetsControllerCompat c = new androidx.core.view.WindowInsetsControllerCompat(w, w.getDecorView());
                c.setAppearanceLightStatusBars(light);
                c.setAppearanceLightNavigationBars(light);
                int bg = light ? 0xFFF2F2F4 : 0xFF000000;
                w.setStatusBarColor(bg);
                w.setNavigationBarColor(bg);
                w.getDecorView().setBackgroundColor(bg);
            } catch (Exception ignored) {}
        });
        call.resolve();
    }

    // The home screen widget gets the saved TVs from the app
    @PluginMethod
    public void syncWidget(PluginCall call) {
        String d = call.getString("data", "{}");
        try { new JSONObject(d); } catch (Exception e) { call.reject("Bad data"); return; }
        Context c = getContext().getApplicationContext();
        BeamWidget.prefs(c).edit().putString("data", d).apply();
        try { BeamWidget.updateAll(c); } catch (Exception ignored) {}
        call.resolve();
    }

    // Asks the home screen to place the widget (Android shows its own "Add" box)
    @PluginMethod
    public void pinWidget(PluginCall call) {
        JSObject o = new JSObject();
        try {
            android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(getContext());
            boolean ok = m.isRequestPinAppWidgetSupported()
                && m.requestPinAppWidget(new android.content.ComponentName(getContext(), BeamWidget.class), null, null);
            o.put("asked", ok);
        } catch (Exception e) { o.put("asked", false); }
        call.resolve(o);
    }

    // Called by MainActivity when a phone volume button is pressed while Beam is open
    void volumeKey(String which) {
        JSObject o = new JSObject();
        o.put("key", which);
        notifyListeners("volumeKey", o);
    }
}
