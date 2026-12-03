package com.gordillo.modos.engine;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Lo que el bloqueo necesita saber del estado de los ciclos (D19), en un objeto que no cambia: el contador la
 * construye tras cada consulta y la publica; el bloqueador la lee sin cerrojo y sin tocar la base.
 *
 *  - bloqueadas: apps restringidas que hay que sacar de la pantalla, con el motivo, el fin de la espera y el
 *    progreso de sus reglas (para la superposicion).
 *  - delante: restringidas con una sesion abierta (sin pausa) segun el contador; el respaldo sin accesibilidad
 *    (D26) solo sabe lo que esta delante por aqui.
 *  - sinUso (D7): sin acceso a los datos de uso no se puede contar, asi que todas las restringidas quedan bloqueadas.
 *
 * El fin de la espera se guarda en reloj monotonico (elapsed): es constante mientras dure el bloqueo, asi que dos
 * instantaneas del mismo estado tomadas en momentos distintos son iguales y no se vuelven a publicar.
 */
public final class Instantanea {
    public enum Motivo { LIMITE, SIN_USO }

    public static final long SIN_FIN = -1;

    public static final class App {
        public final String paquete;
        public final Motivo motivo;
        public final int ciclo;
        /** Instante del bloqueo (wall), o Ciclo.NUNCA. */
        public final long bloqueadoEn;
        /** Fin de la espera en elapsed del arranque actual, o SIN_FIN. */
        public final long finEsperaElapsed;
        public final long limiteMs;
        /** Reglas congeladas (habito -> objetivo) y progreso confirmado (habito -> ms). */
        public final Map<String, Long> reglas, progreso;

        App(String paquete, Motivo motivo, int ciclo, long bloqueadoEn, long finEsperaElapsed, long limiteMs,
            Map<String, Long> reglas, Map<String, Long> progreso) {
            this.paquete = paquete;
            this.motivo = motivo;
            this.ciclo = ciclo;
            this.bloqueadoEn = bloqueadoEn;
            this.finEsperaElapsed = finEsperaElapsed;
            this.limiteMs = limiteMs;
            this.reglas = Collections.unmodifiableMap(new LinkedHashMap<>(reglas));
            this.progreso = Collections.unmodifiableMap(new TreeMap<>(progreso));
        }

        /** Ms de espera que quedan vistos en el elapsed dado (0 si ya se cumplio), o SIN_FIN. */
        public long esperaRestante(long elapsed) {
            return finEsperaElapsed == SIN_FIN ? SIN_FIN : Math.max(0, finEsperaElapsed - elapsed);
        }

        public long progreso(String habito) { Long p = progreso.get(habito); return p == null ? 0 : p; }

        @Override public boolean equals(Object o) {
            if (!(o instanceof App)) return false;
            App a = (App) o;
            return a.paquete.equals(paquete) && a.motivo == motivo && a.ciclo == ciclo && a.bloqueadoEn == bloqueadoEn
                    && a.finEsperaElapsed == finEsperaElapsed && a.limiteMs == limiteMs && a.reglas.equals(reglas)
                    && a.progreso.equals(progreso);
        }

        @Override public int hashCode() { return paquete.hashCode() * 31 + (int) bloqueadoEn; }

        @Override public String toString() {
            return paquete + "(" + motivo + (finEsperaElapsed != SIN_FIN ? " fin=" + finEsperaElapsed : "") + ")";
        }
    }

    public static final Instantanea VACIA = new Instantanea(Collections.<String, App>emptyMap(), Collections.<String>emptySet(), false);

    public final Map<String, App> bloqueadas;
    public final Set<String> delante;
    public final boolean sinUso;

    private Instantanea(Map<String, App> bloqueadas, Set<String> delante, boolean sinUso) {
        this.bloqueadas = Collections.unmodifiableMap(bloqueadas);
        this.delante = Collections.unmodifiableSet(delante);
        this.sinUso = sinUso;
    }

    /**
     * @param ciclos       ciclos actuales
     * @param restringidas apps restringidas en la configuracion deseada
     * @param delante      restringidas con sesion abierta sin pausa
     * @param sinUso       falta el acceso a los datos de uso (D7)
     */
    public static Instantanea de(Collection<Ciclo> ciclos, Collection<String> restringidas, Collection<String> delante,
                                 boolean sinUso, Reloj ahora) {
        Map<String, App> b = new TreeMap<>();
        Map<String, Ciclo> porApp = new TreeMap<>();
        if (ciclos != null) for (Ciclo c : ciclos) porApp.put(c.paquete, c);
        if (sinUso) {
            for (String p : restringidas) {
                Ciclo c = porApp.get(p);
                b.put(p, new App(p, Motivo.SIN_USO, c == null ? 0 : c.numero, Ciclo.NUNCA, SIN_FIN,
                        c == null ? 0 : c.config.limiteMs, Collections.<String, Long>emptyMap(), Collections.<String, Long>emptyMap()));
            }
        } else {
            for (Ciclo c : porApp.values()) {
                if (c.estado != Ciclo.Estado.BLOQUEADO) continue;
                b.put(c.paquete, new App(c.paquete, Motivo.LIMITE, c.numero, c.bloqueadoEn,
                        ahora.elapsed + c.esperaRestante(ahora), c.config.limiteMs, c.config.reglas, c.progreso));
            }
        }
        Set<String> d = new LinkedHashSet<>();
        if (delante != null) for (String p : delante) if (restringidas.contains(p)) d.add(p);
        return new Instantanea(b, d, sinUso);
    }

    public boolean bloqueada(String paquete) { return paquete != null && bloqueadas.containsKey(paquete); }

    public App app(String paquete) { return paquete == null ? null : bloqueadas.get(paquete); }

    /** Bloqueadas que el contador ve delante. */
    public Set<String> bloqueadasDelante() {
        Set<String> s = new LinkedHashSet<>();
        for (String p : delante) if (bloqueadas.containsKey(p)) s.add(p);
        return s;
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof Instantanea)) return false;
        Instantanea i = (Instantanea) o;
        return i.sinUso == sinUso && i.bloqueadas.equals(bloqueadas) && i.delante.equals(delante);
    }

    @Override public int hashCode() { return bloqueadas.hashCode() * 31 + delante.hashCode(); }

    @Override public String toString() {
        return "bloqueadas=" + bloqueadas.values() + " delante=" + delante + (sinUso ? " SIN_USO" : "");
    }
}
