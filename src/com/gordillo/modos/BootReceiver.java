package com.gordillo.modos;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Arranca el servicio al encender la tablet. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        c.startForegroundService(new Intent(c, MonitorService.class));
    }
}
