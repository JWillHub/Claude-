package io.github.jwillhub.lumen;

import android.content.Intent;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

// RCWidget.update({ items, accent }) refreshes the Continue Watching home screen widget.
// When Lumen is opened from the widget, the page gets an "open" event with { k }: the entry that was tapped
// (empty for the widget's header, which opens Watching).
@CapacitorPlugin(name = "RCWidget")
public class RCWidgetPlugin extends Plugin {

    @PluginMethod
    public void update(PluginCall call) {
        LumenWidget.save(getContext(), call.getData().toString());
        call.resolve();
    }

    @Override
    public void load() {
        try { take(getActivity().getIntent()); } catch (Exception ignored) {}
    }

    @Override
    protected void handleOnNewIntent(Intent intent) {
        super.handleOnNewIntent(intent);
        take(intent);
    }

    private void take(Intent i) {
        if (i == null || !i.hasExtra(LumenWidget.EXTRA)) return;
        String k = i.getStringExtra(LumenWidget.EXTRA);
        i.removeExtra(LumenWidget.EXTRA);
        JSObject o = new JSObject();
        o.put("k", k == null ? "" : k);
        notifyListeners("open", o, true);   // kept until the page starts listening (cold start)
    }
}
