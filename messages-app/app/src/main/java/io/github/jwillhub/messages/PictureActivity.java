package io.github.jwillhub.messages;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

/** A picture from a chat, full screen. Pinch to zoom, drag to look around. */
public final class PictureActivity extends Activity {
    private final Matrix m = new Matrix();
    private float scale = 1f, lastX, lastY;
    private ImageView img;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Base.fade(this);
        getWindow().setDecorFitsSystemWindows(false);
        Uri u = getIntent().getData();
        Theme t = Theme.load(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(img, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.END);
        ImageView share = Ui.iconButton(this, "share", t.theirs, t.ink, t.textOn(t.theirs), 48, "Share");
        ImageView close = Ui.iconButton(this, "close", t.theirs, t.ink, t.textOn(t.theirs), 48, "Close");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)); lp.leftMargin = Ui.dp(this, 12);
        bar.addView(share); bar.addView(close, lp);
        FrameLayout.LayoutParams bl = Ui.frame(-1, -2, Gravity.TOP);
        root.addView(bar, bl);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets s = ins.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
            bar.setPadding(Ui.dp(this, 16), s.top + Ui.dp(this, 12), Ui.dp(this, 16), 0);
            return ins;
        });
        close.setOnClickListener(v -> finish());
        share.setOnClickListener(v -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("image/*")
                .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share")));
        setContentView(root);

        new Thread(() -> {
            try {
                Bitmap bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), u), (d, info, src) -> {
                    int w = info.getSize().getWidth();
                    if (w > 2400) d.setTargetSize(2400, Math.round(info.getSize().getHeight() * 2400f / w));
                });
                runOnUiThread(() -> img.setImageBitmap(bm));
            } catch (Exception ignored) { }
        }).start();

        ScaleGestureDetector sg = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                float f = d.getScaleFactor(), next = Math.max(1f, Math.min(6f, scale * f));
                f = next / scale; scale = next;
                if (img.getScaleType() != ImageView.ScaleType.MATRIX) { m.set(img.getImageMatrix()); img.setScaleType(ImageView.ScaleType.MATRIX); }
                m.postScale(f, f, d.getFocusX(), d.getFocusY());
                img.setImageMatrix(m);
                return true;
            }
        });
        img.setOnTouchListener((v, e) -> {
            sg.onTouchEvent(e);
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { lastX = e.getX(); lastY = e.getY(); }
            else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !sg.isInProgress() && e.getPointerCount() == 1 && scale > 1f) {
                m.postTranslate(e.getX() - lastX, e.getY() - lastY);
                img.setImageMatrix(m);
                lastX = e.getX(); lastY = e.getY();
            } else if (e.getActionMasked() == MotionEvent.ACTION_POINTER_UP) { lastX = e.getX(); lastY = e.getY(); }
            if (scale <= 1.01f && e.getActionMasked() == MotionEvent.ACTION_UP) { scale = 1f; img.setScaleType(ImageView.ScaleType.FIT_CENTER); }
            return true;
        });
    }
}
