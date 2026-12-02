package com.gordillo.modos.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Configuracion de una app restringida: limite de uso, espera y reglas de habitos (habito -> objetivo en ms). */
public final class ConfigRestringida {
    public final String paquete;
    public final long limiteMs, esperaMs;
    public final Map<String, Long> reglas;

    public ConfigRestringida(String paquete, long limiteMs, long esperaMs, Map<String, Long> reglas) {
        if (paquete == null || paquete.isEmpty()) throw new IllegalArgumentException("paquete vacio");
        if (limiteMs <= 0 || esperaMs <= 0) throw new IllegalArgumentException("limite y espera deben ser > 0");
        this.paquete = paquete;
        this.limiteMs = limiteMs;
        this.esperaMs = esperaMs;
        this.reglas = Collections.unmodifiableMap(new LinkedHashMap<>(reglas == null ? Collections.<String, Long>emptyMap() : reglas));
    }

    public ConfigRestringida conReglas(Map<String, Long> r) { return new ConfigRestringida(paquete, limiteMs, esperaMs, r); }

    /** Reglas como texto "habito=ms" por linea, para guardarlas congeladas con el ciclo. */
    public String reglasTexto() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Long> e : reglas.entrySet()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    public static Map<String, Long> reglasDe(String texto) {
        Map<String, Long> m = new LinkedHashMap<>();
        if (texto == null || texto.isEmpty()) return m;
        for (String l : texto.split("\n")) {
            int i = l.lastIndexOf('=');
            if (i > 0) m.put(l.substring(0, i), Long.parseLong(l.substring(i + 1)));
        }
        return m;
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof ConfigRestringida)) return false;
        ConfigRestringida c = (ConfigRestringida) o;
        return c.paquete.equals(paquete) && c.limiteMs == limiteMs && c.esperaMs == esperaMs && c.reglas.equals(reglas);
    }

    @Override public int hashCode() { return paquete.hashCode(); }

    @Override public String toString() { return paquete + " limite=" + limiteMs + " espera=" + esperaMs + " reglas=" + reglas; }
}
