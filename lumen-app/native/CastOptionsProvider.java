package io.github.jwillhub.lumen;

import android.content.Context;
import com.google.android.gms.cast.framework.CastOptions;
import com.google.android.gms.cast.framework.OptionsProvider;
import com.google.android.gms.cast.framework.SessionProvider;
import java.util.List;

// Casting to TVs with Chromecast built in (VIZIO and others) opens Lumen's own TV screen (lumen/receiver/ on GitHub Pages),
// registered in the Google Cast developer console as app D7E9FAAB.
public class CastOptionsProvider implements OptionsProvider {
    @Override
    public CastOptions getCastOptions(Context context) {
        return new CastOptions.Builder()
            .setReceiverApplicationId("D7E9FAAB")
            .build();
    }

    @Override
    public List<SessionProvider> getAdditionalSessionProviders(Context context) { return null; }
}
