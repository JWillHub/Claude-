package io.github.jwillhub.browser;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.Patterns;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebViewDatabase;
import android.widget.FrameLayout;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.function.Consumer;

/** The part both looks share: tabs, tracker blocking, counts and the wipe. */
final class Browser {
    static final String TAG = "Browser";

    interface Ui {
        void changed();
        void progress(int percent);
    }

    static final class Tab {
        WebView web;
        String url = "";
        String title = "";
        int blocked;
        Bitmap thumb;
    }

    static final class Stats {
        int tabs, pages, cookies, data;
        @Override public String toString() { return "tabs=" + tabs + " pages=" + pages + " cookies=" + cookies + " data=" + data; }
    }

    // Ad and tracking hosts (and everything under them). Requests to these from inside a page are dropped.
    static final String[] BLOCK = {
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com", "googletagmanager.com",
        "googletagservices.com", "adservice.google.com", "app-measurement.com", "connect.facebook.net", "facebook.net",
        "scorecardresearch.com", "quantserve.com", "quantcount.com", "adnxs.com", "rubiconproject.com", "pubmatic.com",
        "openx.net", "criteo.com", "criteo.net", "taboola.com", "outbrain.com", "amazon-adsystem.com", "adsrvr.org",
        "casalemedia.com", "moatads.com", "hotjar.com", "mixpanel.com", "segment.io", "bat.bing.com", "analytics.tiktok.com",
        "ads-twitter.com", "ads.linkedin.com", "chartbeat.com", "chartbeat.net", "nr-data.net", "yieldmo.com",
        "sharethrough.com", "teads.tv", "smartadserver.com", "3lift.com", "indexww.com", "bidswitch.net", "demdex.net",
        "omtrdc.net", "everesttech.net", "krxd.net", "bluekai.com", "addthis.com", "media.net", "serving-sys.com",
        "advertising.com", "adform.net", "contextweb.com", "lijit.com", "sonobi.com", "gumgum.com", "33across.com",
        "id5-sync.com", "crwdcntrl.net", "tapad.com", "rlcdn.com", "agkn.com", "mathtag.com", "doubleverify.com",
        "adsafeprotected.com", "fullstory.com", "mouseflow.com", "clarity.ms", "zedo.com", "adcolony.com", "unityads.unity3d.com"
    };

    final Activity a;
    final FrameLayout holder;
    final Ui ui;
    final Handler main = new Handler(Looper.getMainLooper());
    final ArrayList<Tab> tabs = new ArrayList<>();
    final LinkedHashSet<String> hosts = new LinkedHashSet<>();
    int cur = -1;
    int pages;
    View fullscreen;

    Browser(Activity a, FrameLayout holder, Ui ui) {
        this.a = a;
        this.holder = holder;
        this.ui = ui;
        CookieManager.getInstance().setAcceptCookie(true);
    }

    Tab current() { return cur >= 0 && cur < tabs.size() ? tabs.get(cur) : null; }

    static boolean blocked(String host) {
        for (String b : BLOCK) if (host.equals(b) || host.endsWith("." + b)) return true;
        return false;
    }

    /** Turns what was typed into an address: a web address as is, anything else a DuckDuckGo search. */
    static String address(String in) {
        String s = in.trim();
        if (s.isEmpty()) return null;
        if (s.startsWith("http://") || s.startsWith("https://")) return s;
        if (!s.contains(" ") && (Patterns.WEB_URL.matcher(s).matches() || s.startsWith("localhost"))) return "https://" + s;
        return "https://duckduckgo.com/?q=" + Uri.encode(s);
    }

    /** Opens what was typed in a new tab. */
    void openNew(String input) {
        String url = address(input);
        if (url == null) return;
        Tab t = new Tab();
        t.web = make(t);
        t.url = url;
        tabs.add(t);
        show(tabs.size() - 1);
        t.web.loadUrl(url);
    }

    /** Opens what was typed in the tab on screen, or a new one if there is none. */
    void load(String input) {
        Tab t = current();
        if (t == null) { openNew(input); return; }
        String url = address(input);
        if (url == null) return;
        t.url = url;
        t.web.loadUrl(url);
        ui.changed();
    }

    void show(int i) {
        Tab old = current();
        if (old != null && old.web.getParent() != null) {
            snap(old);
            old.web.onPause();
            holder.removeView(old.web);
        }
        cur = i;
        Tab t = current();
        if (t != null) {
            if (t.web.getParent() != null) ((ViewGroup) t.web.getParent()).removeView(t.web);
            holder.addView(t.web, 0, new FrameLayout.LayoutParams(-1, -1));
            t.web.onResume();
        }
        ui.changed();
    }

    /** Takes the tab off screen without closing it. */
    void hide() {
        Tab t = current();
        if (t != null && t.web.getParent() != null) { snap(t); t.web.onPause(); holder.removeView(t.web); }
    }

    void close(int i) {
        if (i < 0 || i >= tabs.size()) return;
        Tab t = tabs.remove(i);
        holder.removeView(t.web);
        t.web.stopLoading();
        t.web.destroy();
        if (cur == i) cur = -1;
        else if (cur > i) cur--;
        ui.changed();
    }

    /** A small picture of the page, for tab cards. */
    void snap(Tab t) {
        WebView w = t.web;
        if (w.getWidth() <= 0 || w.getHeight() <= 0) return;
        try {
            Bitmap b = Bitmap.createBitmap(w.getWidth() / 3, w.getHeight() / 3, Bitmap.Config.RGB_565);
            Canvas c = new Canvas(b);
            c.scale(1f / 3, 1f / 3);
            c.translate(-w.getScrollX(), -w.getScrollY());
            w.draw(c);
            t.thumb = b;
        } catch (Throwable ignored) { }
    }

    boolean back() {
        Tab t = current();
        if (t != null && t.web.canGoBack()) { t.web.goBack(); return true; }
        return false;
    }

    private WebView make(Tab t) {
        WebView w = new WebView(a);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setSafeBrowsingEnabled(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false);
        w.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String h = r.getUrl().getHost();
                if (h != null && !r.isForMainFrame() && blocked(h.toLowerCase())) {
                    main.post(() -> { t.blocked++; if (t == current()) ui.changed(); });
                    return new WebResourceResponse("text/plain", "utf-8", 204, "No Content", null, new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }

            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String sch = r.getUrl().getScheme();
                if ("http".equals(sch) || "https".equals(sch)) return false;
                if ("tel".equals(sch) || "mailto".equals(sch) || "sms".equals(sch) || "geo".equals(sch) || "market".equals(sch)) {
                    try { a.startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (Exception ignored) { }
                }
                return true;
            }

            @Override public void onPageStarted(WebView v, String url, Bitmap favicon) {
                t.url = url;
                t.blocked = 0;
                String h = Uri.parse(url).getHost();
                if (h != null) hosts.add(h);
                if (t == current()) ui.changed();
            }

            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
                if (!reload) pages++;
                t.url = url;
                if (t == current()) ui.changed();
            }

            @Override public void onPageFinished(WebView v, String url) {
                t.url = url;
                if (v.getTitle() != null) t.title = v.getTitle();
                Log.i(TAG, "page " + url + " title=" + t.title + " blocked=" + t.blocked);
                if (t == current()) ui.changed();
            }

            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                int i = tabs.indexOf(t);
                if (i >= 0) close(i);
                return true;
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) { if (t == current()) ui.progress(p); }

            @Override public void onReceivedTitle(WebView v, String title) { t.title = title; if (t == current()) ui.changed(); }

            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
                fullscreen = view;
                view.setBackgroundColor(0xff000000);
                decor.addView(view, new FrameLayout.LayoutParams(-1, -1));
            }

            @Override public void onHideCustomView() {
                if (fullscreen != null) ((ViewGroup) a.getWindow().getDecorView()).removeView(fullscreen);
                fullscreen = null;
            }
        });
        w.setDownloadListener((url, agent, disposition, mime, length) -> {
            try {
                String name = URLUtil.guessFileName(url, disposition, mime);
                DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                r.addRequestHeader("User-Agent", agent);
                r.setMimeType(mime);
                r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                ((DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(r);
            } catch (Exception e) { Log.w(TAG, "download failed", e); }
        });
        return w;
    }

    /** Counts what the browser is holding right now. */
    void stats(Iterable<String> forHosts, Consumer<Stats> done) {
        Stats s = new Stats();
        s.tabs = tabs.size();
        s.pages = pages;
        CookieManager cm = CookieManager.getInstance();
        HashSet<String> seen = new HashSet<>();
        for (String h : forHosts) {
            String c = cm.getCookie("https://" + h);
            if (c == null) continue;
            for (String part : c.split(";")) {
                String name = part.trim().split("=", 2)[0];
                if (!name.isEmpty()) seen.add(h + "|" + name);
            }
        }
        s.cookies = seen.size();
        WebStorage.getInstance().getOrigins(new ValueCallback<Map>() {
            @Override public void onReceiveValue(Map m) {
                s.data = m == null ? 0 : m.size();
                done.accept(s);
            }
        });
    }

    void stats(Consumer<Stats> done) { stats(new ArrayList<>(hosts), done); }

    /**
     * Clears what is asked for, then counts again so the screen shows what is left.
     * done gets {before, after}.
     */
    void wipe(boolean closeTabs, boolean history, boolean cookies, boolean data, Consumer<Stats[]> done) {
        ArrayList<String> old = new ArrayList<>(hosts);
        stats(old, before -> {
            Log.i(TAG, "wipe start " + before);
            if (data) {
                WebView any = tabs.isEmpty() ? new WebView(a) : tabs.get(0).web;
                any.clearCache(true);
                any.clearFormData();
                if (tabs.isEmpty()) any.destroy();
                WebStorage.getInstance().deleteAllData();
                WebViewDatabase db = WebViewDatabase.getInstance(a);
                db.clearHttpAuthUsernamePassword();
                db.clearFormData();
                WebView.clearClientCertPreferences(null);
            }
            if (history) {
                for (Tab t : tabs) t.web.clearHistory();
                pages = 0;
            }
            if (closeTabs) {
                for (Tab t : tabs) {
                    holder.removeView(t.web);
                    t.web.stopLoading();
                    t.web.destroy();
                }
                tabs.clear();
                cur = -1;
            }
            if (cookies && (closeTabs || history)) hosts.clear();
            Runnable after = () -> main.postDelayed(() -> stats(old, a2 -> {
                Log.i(TAG, "wiped " + a2);
                ui.changed();
                done.accept(new Stats[]{before, a2});
            }), 500);
            if (cookies) CookieManager.getInstance().removeAllCookies(ok -> { CookieManager.getInstance().flush(); after.run(); });
            else after.run();
        });
    }

    void destroy() {
        for (Tab t : tabs) t.web.destroy();
        tabs.clear();
    }
}
