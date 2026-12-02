package com.gordillo.modos;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Control de emergencia desde el PC. En el manifiesto esta protegido por WRITE_SECURE_SETTINGS,
 * que solo tiene el shell de ADB (las apps normales no pueden enviarlo).
 *
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.RESCATE
 *       apaga el bloqueo y los limites
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.FUNCION -e f limites --ez on true
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.ESTADO
 *       escribe el estado en el diagnostico
 */
public class Rescate extends BroadcastReceiver {
    static final String RESCATE = "com.gordillo.modos.RESCATE", FUNCION = "com.gordillo.modos.FUNCION",
            ESTADO = "com.gordillo.modos.ESTADO";

    @Override public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        switch (a) {
            case RESCATE:
                Funciones.poner(c, Funciones.BLOQUEO, false);
                Funciones.poner(c, Funciones.LIMITES, false);
                Diag.log(c, "RESCATE", "bloqueo y limites apagados desde ADB");
                break;
            case FUNCION: {
                String f = i.getStringExtra("f");
                if (Funciones.LIMITES.equals(f) || Funciones.BLOQUEO.equals(f)) Funciones.poner(c, f, i.getBooleanExtra("on", false));
                else Diag.log(c, "RESCATE", "funcion desconocida: " + f);
                break;
            }
            case ESTADO:
                Diag.log(c, "ESTADO", "modo=" + Modes.actual(c) + " " + Funciones.estado(c)
                        + " db_version=" + LimitesDb.version(c) + " version=" + BuildInfo.version(c));
                break;
            default:
                Diag.log(c, "RESCATE", "accion desconocida: " + a);
        }
    }
}
