package io.github.jwillhub.tiles;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.util.DisplayMetrics;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

// Wallpaper work: copy a picked photo into the app, blur it, and set it on home, lock screen or both.
final class Wall {
    static final int MAX_SIDE = 2600;
    static final int KEEP = 24;

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "wallpapers");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    // Copies the picked picture (turned the right way up and sized for the phone) and returns the saved file
    static File savePick(Context c, Uri uri) throws IOException {
        Bitmap b;
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.Source src = ImageDecoder.createSource(c.getContentResolver(), uri);
            b = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                int big = Math.max(w, h);
                if (big > MAX_SIDE) {
                    float f = MAX_SIDE / (float) big;
                    decoder.setTargetSize(Math.max(1, Math.round(w * f)), Math.max(1, Math.round(h * f)));
                }
            });
        } else {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > MAX_SIDE * 2) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) { b = BitmapFactory.decodeStream(in, null, o2); }
        }
        if (b == null) throw new IOException("That picture couldn't be opened");
        File f = new File(dir(c), "w-" + System.currentTimeMillis() + ".jpg");
        try (FileOutputStream out = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.JPEG, 92, out); }
        prune(c);
        return f;
    }

    static List<File> picks(Context c) {
        File[] fs = dir(c).listFiles((d, n) -> n.endsWith(".jpg"));
        List<File> list = new ArrayList<>();
        if (fs == null) return list;
        Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        list.addAll(Arrays.asList(fs));
        return list;
    }

    static void prune(Context c) {
        List<File> l = picks(c);
        for (int i = KEEP; i < l.size(); i++) l.get(i).delete();
    }

    static int flags(String which) {
        if ("home".equals(which)) return WallpaperManager.FLAG_SYSTEM;
        if ("lock".equals(which)) return WallpaperManager.FLAG_LOCK;
        return WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK;
    }

    // path == null means a solid color
    static void apply(Context c, String path, int color, String which, int blur) throws IOException {
        Bitmap b;
        if (path != null && !path.isEmpty()) {
            b = BitmapFactory.decodeFile(path);
            if (b == null) throw new IOException("That picture is gone");
            if (blur > 0) b = blur(b, blur);
        } else {
            DisplayMetrics dm = c.getResources().getDisplayMetrics();
            int w = Math.max(dm.widthPixels, 720), h = Math.max(dm.heightPixels, 1280);
            b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            b.eraseColor(color | 0xFF000000);
        }
        WallpaperManager wm = WallpaperManager.getInstance(c);
        wm.setBitmap(b, null, true, flags(which));
    }

    // Soft blur: shrink, blur with three box passes, grow back (smooth and quick on big photos)
    static Bitmap blur(Bitmap src, int amount) {
        int a = Math.max(1, Math.min(25, amount));
        int scale = 6;
        int w = Math.max(1, src.getWidth() / scale), h = Math.max(1, src.getHeight() / scale);
        Bitmap small = Bitmap.createScaledBitmap(src, w, h, true).copy(Bitmap.Config.ARGB_8888, true);
        int r = Math.max(1, Math.round(a / 2f));
        int[] px = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        int[] tmp = new int[w * h];
        for (int pass = 0; pass < 3; pass++) {
            boxH(px, tmp, w, h, r);
            boxV(tmp, px, w, h, r);
        }
        small.setPixels(px, 0, w, 0, 0, w, h);
        return Bitmap.createScaledBitmap(small, src.getWidth(), src.getHeight(), true);
    }

    private static void boxH(int[] in, int[] out, int w, int h, int r) {
        int div = r * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int p = in[row + Math.min(w - 1, Math.max(0, i))];
                sr += (p >> 16) & 255; sg += (p >> 8) & 255; sb += p & 255;
            }
            for (int x = 0; x < w; x++) {
                out[row + x] = 0xFF000000 | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int add = in[row + Math.min(w - 1, x + r + 1)];
                int rem = in[row + Math.max(0, x - r)];
                sr += ((add >> 16) & 255) - ((rem >> 16) & 255);
                sg += ((add >> 8) & 255) - ((rem >> 8) & 255);
                sb += (add & 255) - (rem & 255);
            }
        }
    }

    private static void boxV(int[] in, int[] out, int w, int h, int r) {
        int div = r * 2 + 1;
        for (int x = 0; x < w; x++) {
            int sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int p = in[Math.min(h - 1, Math.max(0, i)) * w + x];
                sr += (p >> 16) & 255; sg += (p >> 8) & 255; sb += p & 255;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = 0xFF000000 | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int add = in[Math.min(h - 1, y + r + 1) * w + x];
                int rem = in[Math.max(0, y - r) * w + x];
                sr += ((add >> 16) & 255) - ((rem >> 16) & 255);
                sg += ((add >> 8) & 255) - ((rem >> 8) & 255);
                sb += (add & 255) - (rem & 255);
            }
        }
    }
}
