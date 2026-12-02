package com.gordillo.modos;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.service.quicksettings.TileService;
import android.util.Log;

/** Arranca el servicio al encender la tablet y despues de actualizar la app. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Log.i(Modes.TAG, "arranque del servicio por " + i.getAction());
        // Tras actualizar, EMUI no vuelve a vincular el boton del panel hasta reiniciar (visto en la fase 1A):
        // se le pide a SystemUI que lo escuche de nuevo
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
            try { TileService.requestListeningState(c, new ComponentName(c, ModeTile.class)); }
            catch (Exception e) { Log.w(Modes.TAG, "no se pudo reactivar el boton del panel", e); }
        }
        try { c.startForegroundService(new Intent(c, MonitorService.class)); }
        catch (Exception e) { Log.w(Modes.TAG, "no se pudo arrancar el servicio", e); }
    }
}
