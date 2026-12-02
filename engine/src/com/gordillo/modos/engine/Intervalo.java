package com.gordillo.modos.engine;

/**
 * Intervalo de tiempo [inicio, fin) en milisegundos de reloj de pared.
 * Pieza basica del contador: las sesiones en primer plano se recortan al ciclo (consumo)
 * y al periodo de bloqueo (habitos).
 *
 * Java puro: el motor no puede depender de android.* (las pruebas lo compilan sin android.jar).
 */
public final class Intervalo {
    public final long inicio, fin;

    public Intervalo(long inicio, long fin) {
        if (fin < inicio) throw new IllegalArgumentException("fin < inicio: " + inicio + " > " + fin);
        this.inicio = inicio;
        this.fin = fin;
    }

    public long duracion() { return fin - inicio; }

    public boolean vacio() { return fin == inicio; }

    /** Parte de este intervalo que cae dentro de [desde, hasta), o null si no se tocan. */
    public Intervalo recortar(long desde, long hasta) {
        long a = Math.max(inicio, desde), b = Math.min(fin, hasta);
        return a < b ? new Intervalo(a, b) : null;
    }

    /** Milisegundos de este intervalo que caen dentro de [desde, hasta). */
    public long solape(long desde, long hasta) {
        Intervalo r = recortar(desde, hasta);
        return r == null ? 0 : r.duracion();
    }

    @Override public boolean equals(Object o) {
        return o instanceof Intervalo && ((Intervalo) o).inicio == inicio && ((Intervalo) o).fin == fin;
    }

    @Override public int hashCode() { return Long.hashCode(inicio) * 31 + Long.hashCode(fin); }

    @Override public String toString() { return "[" + inicio + ", " + fin + ")"; }
}
