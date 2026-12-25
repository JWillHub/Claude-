package io.github.jwillhub.beam;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

// Shown when a Beam widget is placed (or changed): pick which TV the widget is for.
public class BeamWidgetSetup extends Activity {
    private int id = AppWidgetManager.INVALID_APPWIDGET_ID;

    private int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Bundle x = getIntent().getExtras();
        if (x != null) id = x.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        setResult(RESULT_CANCELED, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }

        JSONArray tvs = BeamWidget.tvs(this);
        if (tvs.length() == 1) { pick(tvs.optJSONObject(0).optString("id")); return; }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(22), dp(22), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF0B0B0D); bg.setCornerRadius(dp(28)); bg.setStroke(dp(1), 0x33FFFFFF);
        box.setBackground(bg);

        TextView title = new TextView(this);
        title.setText(tvs.length() == 0 ? "Add your TVs in Beam first" : "Which TV is this widget for?");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, dp(14));
        box.addView(title);

        if (tvs.length() == 0) {
            box.addView(button("Open Beam", v -> {
                Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
                if (i != null) startActivity(i);
                finish();
            }));
        }
        for (int i = 0; i < tvs.length(); i++) {
            JSONObject t = tvs.optJSONObject(i);
            if (t == null) continue;
            final String tid = t.optString("id");
            box.addView(button(t.optString("name", "TV"), v -> pick(tid)));
        }
        setContentView(box);
    }

    private Button button(String text, android.view.View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.BLACK);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xF2FFFFFF); g.setCornerRadius(dp(24));
        b.setBackground(g);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        p.topMargin = dp(10);
        b.setLayoutParams(p);
        b.setOnClickListener(l);
        return b;
    }

    private void pick(String tvId) {
        BeamWidget.prefs(this).edit().putString("tv_" + id, tvId).apply();
        BeamWidget.updateAll(this);
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        finish();
    }
}
