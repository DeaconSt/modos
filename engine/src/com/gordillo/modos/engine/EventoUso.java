package com.gordillo.modos.engine;

/**
 * Evento de uso con tipos propios del motor (no las constantes de Android). Quien consulta los eventos
 * del sistema los traduce a estos tipos; el resto se marca como OTRO y el motor lo ignora.
 */
public final class EventoUso {
    public enum Tipo {
        /** Una actividad pasa a primer plano (ACTIVITY_RESUMED). */
        RESUMED,
        /** Una actividad deja el primer plano (ACTIVITY_PAUSED). */
        PAUSED,
        /** Una actividad deja de verse (ACTIVITY_STOPPED). Respaldo si faltara el PAUSED. */
        STOPPED,
        /** Pantalla apagada (SCREEN_NON_INTERACTIVE): cierra todo. */
        PANTALLA_APAGADA,
        /** Apagado ordenado (DEVICE_SHUTDOWN): cierra todo. */
        APAGADO,
        /** Arranque (DEVICE_STARTUP): lo que siguiera abierto se cierra en el ultimo latido. */
        ARRANQUE,
        OTRO
    }

    public final long ts;
    public final Tipo tipo;
    public final String paquete, clase;

    public EventoUso(long ts, Tipo tipo, String paquete, String clase) {
        if (tipo == null) throw new IllegalArgumentException("tipo null");
        this.ts = ts;
        this.tipo = tipo;
        this.paquete = paquete == null ? "" : paquete;
        this.clase = clase == null ? "" : clase;
    }

    /** Clave para descartar duplicados en el borde del cursor: ts|tipo|paquete|clase. */
    public String clave() { return ts + "|" + tipo + "|" + paquete + "|" + clase; }

    @Override public String toString() { return clave(); }
}
