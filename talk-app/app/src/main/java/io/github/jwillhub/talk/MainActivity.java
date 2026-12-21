package io.github.jwillhub.talk;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.main);
        on(R.id.talk, () -> startActivity(new Intent(this, TalkActivity.class)));
        on(R.id.access, () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        on(R.id.info, () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null))));
        on(R.id.pin, () -> {
            boolean asked = getSystemService(AppWidgetManager.class)
                    .requestPinAppWidget(new ComponentName(this, TalkWidget.class), null, null);
            Log.i("Talk", "pin asked " + asked);
            if (!asked) Toast.makeText(this, R.string.pin_self, Toast.LENGTH_LONG).show();
        });
    }

    @Override protected void onResume() {
        super.onResume();
        boolean ready = PressService.isOn(this);
        findViewById(R.id.talk).setVisibility(ready ? View.VISIBLE : View.GONE);
        findViewById(R.id.setup).setVisibility(ready ? View.GONE : View.VISIBLE);
        findViewById(R.id.pin).setVisibility(ready ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.status)).setText(ready ? R.string.ready : R.string.not_ready);
    }

    private void on(int id, Runnable r) { findViewById(id).setOnClickListener(v -> r.run()); }
}
