package io.github.jwillhub.lumen;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

// The Continue Watching home screen widget. The page sends what's in progress (RCWidget.update); this keeps it,
// downloads the pictures once, and draws: the newest show large, up to three more underneath when there's room.
public class LumenWidget extends AppWidgetProvider {
    static final String EXTRA = "lumenOpen";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final int[][] TILES = {
        { R.id.lw_t0, R.id.lw_t0_img, R.id.lw_t0_title, R.id.lw_t0_bar },
        { R.id.lw_t1, R.id.lw_t1_img, R.id.lw_t1_title, R.id.lw_t1_bar },
        { R.id.lw_t2, R.id.lw_t2_img, R.id.lw_t2_title, R.id.lw_t2_bar },
    };

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { refresh(c, goAsync()); }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) { refresh(c, goAsync()); }

    static void save(Context c, String json) {
        c.getSharedPreferences("widget", Context.MODE_PRIVATE).edit().putString("data", json).apply();
        refresh(c, null);
    }

    private static void refresh(Context c, PendingResult pr) {
        final Context app = c.getApplicationContext();
        IO.execute(() -> {
            try { draw(app); } catch (Throwable ignored) {}
            finally { if (pr != null) pr.finish(); }
        });
    }

    private static void draw(Context c) throws Exception {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, LumenWidget.class));
        if (ids == null || ids.length == 0) return;
        JSONObject d;
        try { d = new JSONObject(c.getSharedPreferences("widget", Context.MODE_PRIVATE).getString("data", "{}")); }
        catch (Exception e) { d = new JSONObject(); }
        JSONArray items = d.optJSONArray("items");
        if (items == null) items = new JSONArray();
        int n = Math.min(4, items.length());
        int accent = parseAccent(d.optString("accent", ""));

        Bitmap[] art = new Bitmap[n];
        Set<String> keep = new HashSet<>();
        for (int i = 0; i < n; i++) {
            String url = items.getJSONObject(i).optString("art", "");
            if (url.isEmpty()) continue;
            keep.add(cacheName(url));
            art[i] = picture(c, url, i == 0 ? 600 : 300);
        }
        tidy(c, keep);

        for (int id : ids) {
            Bundle o = m.getAppWidgetOptions(id);
            boolean tall = o == null || o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) == 0
                || o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) >= 220;
            try {
                m.updateAppWidget(id, views(c, items, n, art, accent, tall, id));
            } catch (Exception tooBig) {
                // pictures too large for the home screen to accept: draw without them rather than not at all
                m.updateAppWidget(id, views(c, items, n, new Bitmap[n], accent, tall, id));
            }
        }
    }

    private static RemoteViews views(Context c, JSONArray items, int n, Bitmap[] art, int accent, boolean tall, int widgetId) throws Exception {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.lumen_widget);
        v.setOnClickPendingIntent(R.id.lw_root, open(c, widgetId * 10, ""));
        if (n == 0) {
            v.setTextViewText(R.id.lw_title, "Nothing in progress");
            v.setTextViewText(R.id.lw_sub, "Anything you start playing shows up here");
            v.setViewVisibility(R.id.lw_img, View.GONE);
            v.setViewVisibility(R.id.lw_bar, View.GONE);
            v.setViewVisibility(R.id.lw_play, View.GONE);
            v.setViewVisibility(R.id.lw_row, View.GONE);
            return v;
        }
        JSONObject h = items.getJSONObject(0);
        v.setTextViewText(R.id.lw_title, h.optString("title", ""));
        v.setTextViewText(R.id.lw_sub, h.optString("sub", ""));
        bar(v, R.id.lw_bar, h.optDouble("pct", 0), accent);
        if (art[0] != null) { v.setImageViewBitmap(R.id.lw_img, art[0]); v.setViewVisibility(R.id.lw_img, View.VISIBLE); }
        else v.setViewVisibility(R.id.lw_img, View.GONE);
        v.setOnClickPendingIntent(R.id.lw_hero, open(c, widgetId * 10 + 1, h.optString("k", "")));

        if (!tall || n < 2) { v.setViewVisibility(R.id.lw_row, View.GONE); return v; }
        v.setViewVisibility(R.id.lw_row, View.VISIBLE);
        for (int t = 0; t < TILES.length; t++) {
            int[] ids = TILES[t];
            int i = t + 1;
            if (i >= n) { v.setViewVisibility(ids[0], View.INVISIBLE); continue; }
            JSONObject it = items.getJSONObject(i);
            v.setViewVisibility(ids[0], View.VISIBLE);
            v.setTextViewText(ids[2], it.optString("title", ""));
            bar(v, ids[3], it.optDouble("pct", 0), accent);
            if (art[i] != null) v.setImageViewBitmap(ids[1], art[i]);
            else v.setImageViewResource(ids[1], android.R.color.transparent);
            v.setOnClickPendingIntent(ids[0], open(c, widgetId * 10 + 1 + i, it.optString("k", "")));
        }
        return v;
    }

    private static void bar(RemoteViews v, int id, double pct, int accent) {
        int p = (int) Math.round(Math.max(0, Math.min(1, pct)) * 1000);
        if (p <= 0) { v.setViewVisibility(id, View.INVISIBLE); return; }
        v.setViewVisibility(id, View.VISIBLE);
        v.setProgressBar(id, 1000, p, false);
        if (Build.VERSION.SDK_INT >= 31) v.setColorStateList(id, "setProgressTintList", ColorStateList.valueOf(accent));
    }

    private static PendingIntent open(Context c, int request, String key) {
        Intent i = new Intent(c, MainActivity.class)
            .setAction("io.github.jwillhub.lumen.WIDGET")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(EXTRA, key);
        return PendingIntent.getActivity(c, request, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // the accent colour from the page ("r,g,b"); white if it can't be read
    private static int parseAccent(String s) {
        try {
            String[] p = s.split(",");
            return Color.rgb(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()));
        } catch (Exception e) { return Color.WHITE; }
    }

    private static String cacheName(String url) { return Integer.toHexString(url.hashCode()) + ".img"; }

    // a picture, downloaded once and kept in the app's cache, scaled down to at most `width` pixels across
    private static Bitmap picture(Context c, String url, int width) {
        try {
            File dir = new File(c.getCacheDir(), "widget");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, cacheName(url));
            if (!f.exists() || f.length() == 0) {
                HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(8000); h.setReadTimeout(8000);
                File tmp = new File(dir, f.getName() + ".part");
                try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                    byte[] b = new byte[16384]; int r;
                    while ((r = in.read(b)) > 0) out.write(b, 0, r);
                } finally { h.disconnect(); }
                if (!tmp.renameTo(f)) return null;
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            if (o.outWidth <= 0) { f.delete(); return null; }
            int s = 1;
            while (o.outWidth / (s * 2) >= width) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            o2.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o2);
            if (b == null) return null;
            if (b.getWidth() > width) {
                Bitmap sc = Bitmap.createScaledBitmap(b, width, Math.max(1, Math.round(b.getHeight() * (float) width / b.getWidth())), true);
                if (sc != b) b.recycle();
                b = sc;
            }
            return b;
        } catch (Exception e) { return null; }
    }

    // drop pictures of shows that are no longer on the widget
    private static void tidy(Context c, Set<String> keep) {
        File[] fs = new File(c.getCacheDir(), "widget").listFiles();
        if (fs == null) return;
        for (File f : fs) if (!keep.contains(f.getName())) f.delete();
    }
}
