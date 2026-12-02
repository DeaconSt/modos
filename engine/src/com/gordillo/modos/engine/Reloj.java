package com.gordillo.modos.engine;

/**
 * Lectura del reloj en un instante: pared (wall), monotonico desde el arranque (elapsed) y numero de arranque.
 * Dentro de un mismo arranque las esperas se miden con elapsed, que no se mueve si alguien cambia la hora;
 * entre arranques solo queda el reloj de pared (BUSINESS_RULES §6).
 */
public final class Reloj {
    public final long wall, elapsed;
    public final int boot;

    public Reloj(long wall, long elapsed, int boot) {
        this.wall = wall;
        this.elapsed = elapsed;
        this.boot = boot;
    }

    /** Instante de pared del arranque actual. */
    public long arranqueWall() { return wall - elapsed; }

    @Override public String toString() { return "wall=" + wall + " elapsed=" + elapsed + " boot=" + boot; }
}
