package com.gordillo.modos.engine;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Posicion de lectura en el flujo de eventos del sistema.
 * La consulta siguiente empieza en ts (con >=) para no perder eventos que compartan el ultimo instante;
 * los que ya se procesaron en ese instante se reconocen por su clave (el "borde") y se descartan.
 */
public final class Cursor {
    private long ts;
    private final Set<String> borde = new LinkedHashSet<>();

    public Cursor(long ts, Set<String> borde) {
        this.ts = ts;
        if (borde != null) this.borde.addAll(borde);
    }

    public long ts() { return ts; }

    public Set<String> borde() { return Collections.unmodifiableSet(borde); }

    /** true si el evento no se ha procesado todavia. */
    public boolean nuevo(EventoUso e) {
        return e.ts > ts || (e.ts == ts && !borde.contains(e.clave()));
    }

    /** Marca el evento como procesado. Se llama en orden de ts. */
    public void avanzar(EventoUso e) {
        if (e.ts < ts) return;
        if (e.ts > ts) { ts = e.ts; borde.clear(); }
        borde.add(e.clave());
    }

    // ---- persistencia (una clave por linea; las claves no contienen saltos de linea) ----

    public String bordeTexto() {
        StringBuilder sb = new StringBuilder();
        for (String k : borde) { if (sb.length() > 0) sb.append('\n'); sb.append(k); }
        return sb.toString();
    }

    public static Cursor desde(long ts, String bordeTexto) {
        Set<String> b = new LinkedHashSet<>();
        if (bordeTexto != null && !bordeTexto.isEmpty()) b.addAll(Arrays.asList(bordeTexto.split("\n")));
        return new Cursor(ts, b);
    }
}
