package com.gordillo.modos;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Interruptores de las funciones nuevas. Todo nace apagado y en un archivo de preferencias propio
 * ("funciones"), separado de las preferencias de los modos ("modos").
 *  - limites: contador de uso y ciclos de las apps restringidas (fase 2 en adelante)
 *  - bloqueo: hacer cumplir los bloqueos (fase 5)
 * Se pueden apagar desde el PC con el receptor de rescate (ver Rescate).
 */
public final class Funciones {
    public static final String LIMITES = "limites", BLOQUEO = "bloqueo";

    private Funciones() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("funciones", Context.MODE_PRIVATE); }

    public static boolean activa(Context c, String f) { return prefs(c).getBoolean(f, false); }

    /**
     * D24: bloqueo solo con limites encendido (si no, se rechaza y devuelve false); apagar limites apaga tambien el
     * bloqueo. Quien escucha las preferencias (MonitorService, GuardianService) activa o quita la accesibilidad.
     */
    public static boolean poner(Context c, String f, boolean on) {
        if (BLOQUEO.equals(f) && on && !activa(c, LIMITES)) {
            Diag.log(c, "FUNCION", "RECHAZADO: bloqueo=true necesita limites=true");
            return false;
        }
        SharedPreferences.Editor e = prefs(c).edit().putBoolean(f, on);
        boolean arrastra = LIMITES.equals(f) && !on && activa(c, BLOQUEO);
        if (arrastra) e.putBoolean(BLOQUEO, false);
        e.commit();
        Diag.log(c, "FUNCION", f + "=" + on + (arrastra ? " (y bloqueo=false)" : ""));
        return true;
    }

    public static String estado(Context c) {
        return LIMITES + "=" + activa(c, LIMITES) + " " + BLOQUEO + "=" + activa(c, BLOQUEO);
    }
}
