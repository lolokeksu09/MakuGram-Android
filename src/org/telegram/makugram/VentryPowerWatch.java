// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.PowerManager;

/** Only an attached chat wallpaper in auto mode needs these events. No worker or polling. */
final class VentryPowerWatch extends BroadcastReceiver {
    private final Context context;
    private Runnable callback;
    private boolean registered;
    private Runnable stopThermal;

    VentryPowerWatch(Context context, Runnable callback) {
        this.context = context;
        this.callback = callback;
        IntentFilter filter = new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(this, filter, Context.RECEIVER_NOT_EXPORTED);
            else context.registerReceiver(this, filter);
            registered = true;
        } catch (RuntimeException unavailable) { /* Settings are also checked when a chat resumes. */ }
        if (Build.VERSION.SDK_INT >= 29) {
            PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (power != null) {
                try { stopThermal = Thermal.listen(power, this::changed); }
                catch (RuntimeException unavailable) { /* Some devices have no thermal service. */ }
            }
        }
    }

    private void changed() {
        if (callback != null) callback.run();
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (PowerManager.ACTION_POWER_SAVE_MODE_CHANGED.equals(intent.getAction())) changed();
    }

    void close() {
        callback = null;
        if (registered) {
            registered = false;
            try { context.unregisterReceiver(this); }
            catch (IllegalArgumentException alreadyRemoved) { /* Context was destroyed. */ }
        }
        if (stopThermal != null) {
            try { stopThermal.run(); }
            catch (RuntimeException unavailable) { /* Thermal service has stopped. */ }
            stopThermal = null;
        }
    }

    private static final class Thermal {
        static Runnable listen(PowerManager power, Runnable changed) {
            PowerManager.OnThermalStatusChangedListener listener = status -> changed.run();
            power.addThermalStatusListener(listener);
            return () -> power.removeThermalStatusListener(listener);
        }
    }
}
