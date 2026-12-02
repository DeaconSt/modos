package com.gordillo.modos.sonda;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Registra arranque, apagado y actualizacion; arranca el servicio. */
public class Arranque extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        Registro.log(c, "ARRANQUE", a);
        if (Intent.ACTION_SHUTDOWN.equals(a)) return;
        try { c.startForegroundService(new Intent(c, SondaService.class).setAction("arranque")); }
        catch (Exception e) { Registro.log(c, "ARRANQUE", "ERROR " + e); }
    }
}
