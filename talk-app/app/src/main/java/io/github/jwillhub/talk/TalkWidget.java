package io.github.jwillhub.talk;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.util.SizeF;
import android.widget.RemoteViews;
import java.util.Map;

public class TalkWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        PendingIntent tap = PendingIntent.getActivity(c, 0,
                new Intent(c, TalkActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        m.updateAppWidget(ids, new RemoteViews(Map.of(
                // the phone picks the nearest one that fits, each time the widget is resized
                new SizeF(40, 40), view(c, R.layout.widget_small, tap),
                new SizeF(150, 40), view(c, R.layout.widget_strip, tap),
                new SizeF(230, 88), view(c, R.layout.widget_wide, tap),
                new SizeF(110, 140), view(c, R.layout.widget_tall, tap),
                new SizeF(230, 150), view(c, R.layout.widget_tall, tap))));
    }

    private static RemoteViews view(Context c, int layout, PendingIntent tap) {
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);
        v.setOnClickPendingIntent(android.R.id.background, tap);
        return v;
    }
}
