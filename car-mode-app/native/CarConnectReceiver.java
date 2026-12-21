package io.github.jwillhub.carmode;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

// Android tells Car mode when any Bluetooth device connects. If it's the car, Car mode opens.
// The car is the device picked in settings, or (until one is picked) any device with "Kia" in its name.
public class CarConnectReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null || !BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction())) return;
        SharedPreferences sp = ctx.getSharedPreferences(CarPlugin.PREFS, Context.MODE_PRIVATE);
        if (!sp.getBoolean("autoOpen", true)) return;

        BluetoothDevice dev;
        if (Build.VERSION.SDK_INT >= 33) dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
        else dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (dev == null) return;

        String address = "", name = "";
        try { address = dev.getAddress(); } catch (SecurityException ignored) {}
        try { String n = dev.getName(); if (n != null) name = n; } catch (SecurityException ignored) {}

        String want = sp.getString("carAddress", "");
        String match = sp.getString("carMatch", "kia");
        boolean isCar;
        if (want != null && !want.isEmpty()) isCar = want.equalsIgnoreCase(address);
        else isCar = match != null && !match.isEmpty() && name.toLowerCase().contains(match.toLowerCase());
        if (!isCar) return;

        sp.edit().putLong("lastCarConnect", System.currentTimeMillis()).putString("lastCarName", name).apply();
        final PendingResult pr = goAsync();
        CarLauncher.open(ctx, () -> { try { pr.finish(); } catch (Exception ignored) {} });
    }
}
