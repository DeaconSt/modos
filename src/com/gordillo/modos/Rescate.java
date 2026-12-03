package com.gordillo.modos;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Control de emergencia desde el PC. En el manifiesto esta protegido por WRITE_SECURE_SETTINGS,
 * que solo tiene el shell de ADB (las apps normales no pueden enviarlo).
 *
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.RESCATE
 *       apaga el bloqueo y los limites
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.FUNCION -e f limites --ez on true
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.OBSERVAR -e paquetes a,b
 *       sustituye la lista de apps observadas por el contador (vacia: ninguna)
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.RESTRINGIR -e paquete p --el limite_ms 60000 --el espera_ms 180000
 *       alta de una app restringida o cambio de limite y espera (se aplica en el siguiente ciclo);
 *       con -e reglas h1=ms,h2=ms sustituye tambien sus reglas (en un alta valen desde el primer ciclo)
 *   ... -a com.gordillo.modos.QUITAR -e paquete p                       (rechazado durante un bloqueo)
 *   ... -a com.gordillo.modos.HABITO -e paquete h  /  QUITAR_HABITO -e paquete h
 *   ... -a com.gordillo.modos.REGLA -e restringida p -e habito h --el objetivo_ms 1800000   (0 = quitar)
 *       el resultado (o "RECHAZADO: motivo") queda en el diagnostico como CONFIG
 *   adb shell am broadcast -n com.gordillo.modos/.Rescate -a com.gordillo.modos.ESTADO
 *       escribe el estado en el diagnostico: totales de las observadas, ciclos y ultimas transiciones
 *   adb shell am start -n com.gordillo.modos/.LimitesActivity   (o .DetallesLimitesActivity)
 *       pantalla tecnica de solo lectura con el mismo estado
 */
public class Rescate extends BroadcastReceiver {
    static final String RESCATE = "com.gordillo.modos.RESCATE", FUNCION = "com.gordillo.modos.FUNCION",
            ESTADO = "com.gordillo.modos.ESTADO", OBSERVAR = "com.gordillo.modos.OBSERVAR",
            RESTRINGIR = "com.gordillo.modos.RESTRINGIR", QUITAR = "com.gordillo.modos.QUITAR",
            HABITO = "com.gordillo.modos.HABITO", QUITAR_HABITO = "com.gordillo.modos.QUITAR_HABITO",
            REGLA = "com.gordillo.modos.REGLA";

    @Override public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        switch (a) {
            case RESCATE:
                Funciones.poner(c, Funciones.BLOQUEO, false);
                Funciones.poner(c, Funciones.LIMITES, false);
                // Por si el servicio no esta vivo para oir el cambio: la accesibilidad de Modos se quita aqui tambien
                Reparacion.quitarAccesibilidad(c, "rescate");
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
                fueraDelHiloPrincipal(c, "OBSERVAR", () -> Diag.log(c, "OBSERVAR", ControlLimites.observar(c, paquetes)));
                break;
            }
            case RESTRINGIR: {
                final String p = i.getStringExtra("paquete");
                final long limite = i.getLongExtra("limite_ms", 0), espera = i.getLongExtra("espera_ms", 0);
                // Opcional: -e reglas habito=ms,habito=ms (sustituye las reglas; en un alta valen ya en el primer ciclo)
                final String texto = i.getStringExtra("reglas");
                final Map<String, Long> reglas;
                if (texto == null) reglas = null;
                else {
                    reglas = new LinkedHashMap<>();
                    try {
                        for (String r : texto.split(",")) {
                            int k = r.lastIndexOf('=');
                            if (k > 0) reglas.put(r.substring(0, k).trim(), Long.parseLong(r.substring(k + 1).trim()));
                        }
                    } catch (NumberFormatException e) {
                        Diag.log(c, "CONFIG", "RECHAZADO: reglas mal escritas: " + texto);
                        break;
                    }
                }
                fueraDelHiloPrincipal(c, "CONFIG", () -> Diag.log(c, "CONFIG", ControlLimites.restringir(c, p, limite, espera, reglas)));
                break;
            }
            case QUITAR: {
                final String p = i.getStringExtra("paquete");
                fueraDelHiloPrincipal(c, "CONFIG", () -> Diag.log(c, "CONFIG", ControlLimites.quitar(c, p)));
                break;
            }
            case HABITO:
            case QUITAR_HABITO: {
                final String p = i.getStringExtra("paquete");
                final boolean poner = HABITO.equals(a);
                fueraDelHiloPrincipal(c, "CONFIG", () -> Diag.log(c, "CONFIG", ControlLimites.habito(c, p, poner)));
                break;
            }
            case REGLA: {
                final String r = i.getStringExtra("restringida"), hab = i.getStringExtra("habito");
                final long obj = i.getLongExtra("objetivo_ms", 0);
                fueraDelHiloPrincipal(c, "CONFIG", () -> Diag.log(c, "CONFIG", ControlLimites.regla(c, r, hab, obj)));
                break;
            }
            case ESTADO:
                fueraDelHiloPrincipal(c, "ESTADO", () -> {
                    Diag.log(c, "ESTADO", "modo=" + Modes.actual(c) + " " + Funciones.estado(c)
                            + " db_version=" + LimitesDb.version(c) + " version=" + BuildInfo.version(c));
                    for (String l : ControlLimites.estado(c)) Diag.log(c, "ESTADO", l);
                    for (String l : ControlLimites.transiciones(c, 10)) Diag.log(c, "ESTADO", "transicion " + l);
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
