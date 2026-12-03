package com.gordillo.modos.engine;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Textos de tiempo de la interfaz (fase 6). Puro y determinista: la zona horaria se pasa (en la app, la del sistema).
 * Reglas: lo que falta se redondea hacia arriba (no prometer antes de tiempo); lo consumido, hacia abajo.
 */
public final class Formato {
    private Formato() {}

    static final long SEG = 1000, MIN = 60 * SEG, HORA = 60 * MIN;

    /** Duracion de configuracion: "45 s", "25 min", "2 h", "1 h 30 min". Los valores no exactos se redondean hacia arriba. */
    public static String duracion(long ms) {
        if (ms <= 0) return "0 min";
        if (ms < MIN) return ((ms + SEG - 1) / SEG) + " s";
        long min = (ms + MIN - 1) / MIN;
        if (min < 60) return min + " min";
        return (min / 60) + " h" + (min % 60 == 0 ? "" : " " + (min % 60) + " min");
    }

    /** Lo que falta: como duracion, pero por debajo de 1 h tambien con segundos si queda menos de 1 min. */
    public static String falta(long ms) { return duracion(Math.max(0, ms)); }

    /** Lo consumido, hacia abajo: "0 min", "12 min", "1 h 5 min"; por debajo de 1 min, segundos. */
    public static String usado(long ms) {
        if (ms <= 0) return "0 min";
        if (ms < MIN) return (ms / SEG) + " s";
        long min = ms / MIN;
        if (min < 60) return min + " min";
        return (min / 60) + " h" + (min % 60 == 0 ? "" : " " + (min % 60) + " min");
    }

    /** Cuenta atras con segundos: "4:05" (min:s) o "1:02:05" (h:min:s), redondeada hacia arriba al segundo. */
    public static String cuentaAtras(long ms) {
        long s = (Math.max(0, ms) + SEG - 1) / SEG;
        long h = s / 3600, m = (s % 3600) / 60, ss = s % 60;
        return h > 0 ? h + ":" + dos(m) + ":" + dos(ss) : m + ":" + dos(ss);
    }

    /** Hora "HH:mm" del instante wall en la zona dada; si no es hoy, "mañana HH:mm" (o la fecha "dd/MM HH:mm"). */
    public static String hora(long wall, long ahora, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(wall);
        String hm = dos(c.get(Calendar.HOUR_OF_DAY)) + ":" + dos(c.get(Calendar.MINUTE));
        int dias = dia(wall, tz) - dia(ahora, tz);
        if (dias == 0) return hm;
        if (dias == 1) return "mañana " + hm;
        return dos(c.get(Calendar.DAY_OF_MONTH)) + "/" + dos(c.get(Calendar.MONTH) + 1) + " " + hm;
    }

    /** Fraccion 0..1 para una barra de progreso. */
    public static float fraccion(long hecho, long total) {
        if (total <= 0) return 1f;
        return Math.max(0f, Math.min(1f, (float) hecho / total));
    }

    private static int dia(long wall, TimeZone tz) {
        return (int) Math.floorDiv(wall + tz.getOffset(wall), 24 * HORA);
    }

    private static String dos(long v) { return v < 10 ? "0" + v : String.valueOf(v); }
}
