package io.github.jwillhub.lunar;

import android.content.Context;
import com.google.android.gms.cast.CastMediaControlIntent;
import com.google.android.gms.cast.framework.CastOptions;
import com.google.android.gms.cast.framework.OptionsProvider;
import com.google.android.gms.cast.framework.SessionProvider;
import java.util.List;

// Casting to TVs with Chromecast built in (VIZIO and others) uses Google's standard video receiver.
public class CastOptionsProvider implements OptionsProvider {
    @Override
    public CastOptions getCastOptions(Context context) {
        return new CastOptions.Builder()
            .setReceiverApplicationId("D7E9FAAB")   // Lunar's own TV page (lunar-cast/), registered in the Google Cast console
            .build();
    }

    @Override
    public List<SessionProvider> getAdditionalSessionProviders(Context context) { return null; }
}
