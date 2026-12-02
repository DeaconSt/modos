package com.gordillo.modos;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Arranca el servicio al encender la tablet y despues de actualizar la app. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Diag.log(c, "ARRANQUE", i.getAction() + " version=" + BuildInfo.version(c));
        // Nota: tras actualizar, EMUI no vuelve a vincular el boton del panel hasta reiniciar la tablet.
        // requestListeningState no lo arregla (solo aplica a tiles "activos"); ver README.
        try { c.startForegroundService(new Intent(c, MonitorService.class)); }
        catch (Exception e) { Diag.error(c, "ARRANQUE", "no se pudo arrancar el servicio", e); }
    }
}
