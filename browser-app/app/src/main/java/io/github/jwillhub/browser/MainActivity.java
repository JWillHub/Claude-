package io.github.jwillhub.browser;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.widget.FrameLayout;

public class MainActivity extends Activity {
    interface Look {
        /** Handles Back; false means nothing was left to go back to. */
        boolean back();
        void open(String url);
        void destroy();
    }

    Look look;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.D = getResources().getDisplayMetrics().density;
        getWindow().setDecorFitsSystemWindows(false);
        FrameLayout root = new FrameLayout(this);
        setContentView(root);
        look = "shade".equals(BuildConfig.FLAVOR) ? new ShadeLook(this, root) : new GlassLook(this, root);
        handle(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handle(i);
    }

    private void handle(Intent i) {
        if (i != null && Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) look.open(i.getData().toString());
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (!look.back()) moveTaskToBack(true);
    }

    @Override protected void onPause() {
        super.onPause();
        CookieManager.getInstance().flush();
    }

    @Override protected void onDestroy() {
        look.destroy();
        super.onDestroy();
    }
}
