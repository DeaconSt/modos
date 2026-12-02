package com.gordillo.modos;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.List;

/**
 * Control de emergencia desde el PC. En el manifiesto esta protegido por WRITE_SECURE_SETTINGS,
 * que solo tiene el shell de ADB (las apps normales no pueden enviarlo).
 *
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.RESCATE
 *       apaga el bloqueo y los limites
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.FUNCION -e f limites --ez on true
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.OBSERVAR -e paquetes a,b
 *       sustituye la lista de apps observadas por el contador (vacia: ninguna)
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.ESTADO
 *       escribe el estado en el diagnostico, con los totales por app observada
 */
public class Rescate extends BroadcastReceiver {
    static final String RESCATE = "com.gordillo.modos.RESCATE", FUNCION = "com.gordillo.modos.FUNCION",
            ESTADO = "com.gordillo.modos.ESTADO", OBSERVAR = "com.gordillo.modos.OBSERVAR";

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
            case OBSERVAR: {
                final List<String> paquetes = new ArrayList<>();
                String extra = i.getStringExtra("paquetes");
                if (extra != null) for (String p : extra.split(",")) if (!p.trim().isEmpty()) paquetes.add(p.trim());
                fueraDelHiloPrincipal(c, "OBSERVAR", () -> Diag.log(c, "OBSERVAR", ContadorLimites.observar(c, paquetes)));
                break;
            }
            case ESTADO:
                fueraDelHiloPrincipal(c, "ESTADO", () -> {
                    Diag.log(c, "ESTADO", "modo=" + Modes.actual(c) + " " + Funciones.estado(c)
                            + " db_version=" + LimitesDb.version(c) + " version=" + BuildInfo.version(c));
                    for (String l : ContadorLimites.estado(c)) Diag.log(c, "ESTADO", l);
                });
                break;
            default:
                Diag.log(c, "RESCATE", "accion desconocida: " + a);
        }
    }

    /** La base de datos no se toca en el hilo principal; goAsync mantiene vivo el receptor mientras tanto. */
    private void fueraDelHiloPrincipal(Context c, String fuente, Runnable r) {
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try { r.run(); }
            catch (Throwable t) { Diag.error(c, fuente, "fallo", t); }
            finally { pr.finish(); }
        }, "rescate").start();
    }
}
