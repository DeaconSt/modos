package com.gordillo.modos;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Debug;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Linea SALUD del diagnostico (fase 7, D41): solo registra, no cambia nada. La escribe MonitorService en su hilo de
 * trabajo al crearse, cada 15 min (Handler: sin alarmas ni despertares nuevos; con la tablet dormida se espacia) y al
 * encender o apagar la pantalla. El PSS (lee smaps, unos ms) solo al crearse y como mucho una vez por hora.
 * Columnas: porque, pid, vida_s, cpu_ms, pss_kb (-1 si no toca), bat, carga, pantalla, interruptores, guardian,
 * accesibilidad, uso, rotacion y el resumen del contador. Nunca lanza.
 */
final class Salud {
    static final long CADA_MS = 15 * 60000L, PSS_MS = 60 * 60000L;
    private static long ultimaPss = -1;

    private Salud() {}

    static void log(Context c, String porque) {
        try {
            long ahora = SystemClock.elapsedRealtime();
            long pss = -1;
            if (ultimaPss < 0 || ahora - ultimaPss >= PSS_MS || "inicio".equals(porque)) {
                pss = Debug.getPss();
                ultimaPss = ahora;
            }
            Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int bat = -1, st = 0, enchufe = 0;
            if (b != null) {
                bat = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                st = b.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
                enchufe = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            }
            boolean carga = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL || enchufe != 0;
            boolean pantalla = c.getSystemService(PowerManager.class).isInteractive();
            int rot = Settings.System.getInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, -1);
            Diag.log(c, "SALUD", porque
                    + " pid=" + Process.myPid()
                    + " vida_s=" + (ahora - Process.getStartElapsedRealtime()) / 1000
                    + " cpu_ms=" + Process.getElapsedCpuTime()
                    + " pss_kb=" + pss
                    + " bat=" + bat + " carga=" + carga + " pantalla=" + pantalla
                    + " " + Funciones.estado(c)
                    + " guardian=" + GuardianService.conectado()
                    + " accesibilidad=" + Reparacion.accesibilidadActiva(c)
                    + " uso=" + Reparacion.accesoUso(c)
                    + " rotacion=" + rot
                    + " " + ContadorLimites.tomarSalud());
        } catch (Throwable t) {
            try { Diag.log(c, "SALUD", porque + " no se pudo medir: " + t); } catch (Throwable ignored) {}
        }
    }
}
