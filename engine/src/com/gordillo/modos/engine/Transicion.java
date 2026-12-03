package com.gordillo.modos.engine;

/** Hecho que el motor de ciclos anuncia: se guarda en el registro y se usa para los avisos. */
public final class Transicion {
    public enum Tipo { ALTA, BAJA, AVISO, BLOQUEO, REGLA_CUMPLIDA, DESBLOQUEO }

    public final String paquete;
    public final int ciclo;
    public final Tipo tipo;
    /** Instante del hecho (wall): calculado para BLOQUEO y DESBLOQUEO, no el de deteccion. */
    public final long wall;
    public final String detalle;

    public Transicion(String paquete, int ciclo, Tipo tipo, long wall, String detalle) {
        this.paquete = paquete;
        this.ciclo = ciclo;
        this.tipo = tipo;
        this.wall = wall;
        this.detalle = detalle == null ? "" : detalle;
    }

    @Override public String toString() { return paquete + "#" + ciclo + " " + tipo + " @" + wall + (detalle.isEmpty() ? "" : " " + detalle); }
}
