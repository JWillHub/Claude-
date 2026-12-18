package io.github.jwillhub.dawn;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import org.json.JSONObject;

// A Quick Settings tile: tap to start the last calming sound (with its volume, mix and sleep timer), tap again to stop.
public class CalmTile extends TileService {

    /** Ask the panel to redraw the tile, e.g. when a sound starts or stops from somewhere else. */
    static void refresh(Context c) {
        if (Build.VERSION.SDK_INT < 24) return;
        try { TileService.requestListeningState(c, new ComponentName(c, CalmTile.class)); } catch (Exception ignored) {}
    }

    @Override public void onStartListening() { draw(); }

    @Override
    public void onClick() {
        if (NoiseService.playing()) {
            try { startService(new Intent(this, NoiseService.class).setAction(NoiseService.ACTION_STOP).putExtra("fadeMs", 900L)); } catch (Exception ignored) {}
            NoiseService.kind = null;
        } else {
            JSONObject s = AlarmStore.settings(this);
            int timer = s.optInt("calmTimer", 0);
            Intent i = new Intent(this, NoiseService.class).setAction(NoiseService.ACTION_PLAY)
                .putExtra("kind", s.optString("calmKind", "rain"))
                .putExtra("volume", (float) (s.optDouble("calmVol", 60) / 100.0))
                .putExtra("minutes", Math.max(0, timer))
                .putExtra("untilAlarm", timer == -1)
                .putExtra("kind2", s.optString("calmKind2", ""))
                .putExtra("volume2", (float) (s.optDouble("calmVol2", 50) / 100.0));
            try {
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
                NoiseService.kind = NoiseEngine.migrate(s.optString("calmKind", "rain"));
            } catch (Exception e) {
                // Android wouldn't let it start from here: open the app instead
                openApp();
            }
        }
        draw();
    }

    private void openApp() {
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 30, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            } else {
                startActivityAndCollapse(open);
            }
        } catch (Exception ignored) {}
    }

    private void draw() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean on = NoiseService.playing();
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel("Calming sounds");
        if (Build.VERSION.SDK_INT >= 29) {
            String k = on ? NoiseService.kind : AlarmStore.settings(this).optString("calmKind", "rain");
            t.setSubtitle(on ? NoiseService.title(k) : "Tap for " + NoiseService.title(k).toLowerCase());
        }
        t.updateTile();
    }
}
