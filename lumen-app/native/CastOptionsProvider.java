package io.github.jwillhub.lumen;

import android.content.Context;
import com.google.android.gms.cast.framework.CastOptions;
import com.google.android.gms.cast.framework.media.CastMediaOptions;
import com.google.android.gms.cast.framework.media.MediaIntentReceiver;
import com.google.android.gms.cast.framework.media.NotificationOptions;
import java.util.Arrays;
import com.google.android.gms.cast.framework.OptionsProvider;
import com.google.android.gms.cast.framework.SessionProvider;
import java.util.List;

// Casting to TVs with Chromecast built in (VIZIO and others) opens Lumen's own TV screen (lumen/receiver/ on GitHub Pages),
// registered in the Google Cast developer console as app D7E9FAAB.
public class CastOptionsProvider implements OptionsProvider {
    @Override
    public CastOptions getCastOptions(Context context) {
        // while casting: play/pause, 10-second skips and stop in the notification shade and on the lock screen
        NotificationOptions note = new NotificationOptions.Builder()
            .setActions(Arrays.asList(MediaIntentReceiver.ACTION_REWIND, MediaIntentReceiver.ACTION_TOGGLE_PLAYBACK,
                MediaIntentReceiver.ACTION_FORWARD, MediaIntentReceiver.ACTION_STOP_CASTING), new int[]{ 0, 1, 2 })
            .setSkipStepMs(10_000)
            .build();
        CastMediaOptions media = new CastMediaOptions.Builder()
            .setNotificationOptions(note)
            .setMediaSessionEnabled(true)
            .build();
        return new CastOptions.Builder()
            .setReceiverApplicationId("D7E9FAAB")
            .setCastMediaOptions(media)
            .build();
    }

    @Override
    public List<SessionProvider> getAdditionalSessionProviders(Context context) { return null; }
}
