package com.gordillo.modos.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Reconstruye las sesiones en primer plano por paquete a partir de los eventos de uso (BUSINESS_RULES §5).
 *
 *  - Un paquete esta en primer plano mientras alguna de sus actividades este en RESUMED.
 *  - Al quedarse sin actividades se anota la pausa; si en menos de HUECO_MS vuelve otra actividad del mismo
 *    paquete la sesion sigue (en EMUI el hueco PAUSED(A) -> RESUMED(B) es de 11-14 ms). Si no, se cierra en la pausa.
 *  - SCREEN_NON_INTERACTIVE y DEVICE_SHUTDOWN cierran todo.
 *  - DEVICE_STARTUP: lo que siguiera abierto se cierra en el ultimo latido guardado, nunca en el arranque
 *    (EMUI no deja PAUSED ni DEVICE_SHUTDOWN al reiniciar). Sin latido posterior al inicio, la sesion no suma.
 *
 * Sigue todos los paquetes (asi una app que empiece a observarse con la sesion ya abierta cuenta desde su alta),
 * pero solo emite intervalos de los observados, recortados a su fecha de alta.
 * El estado (sesiones abiertas) se puede guardar y volver a cargar: procesar los eventos de una vez o en
 * trozos, con el proceso muerto entre medias, da el mismo resultado.
 */
public final class ReconstructorSesiones {
    public static final long HUECO_MS = 1000;
    public static final long SIN_PAUSA = -1;

    public enum Cierre { PAUSA, PANTALLA, APAGADO, LATIDO }

    /** Sesion abierta (instantanea inmutable para guardar o mostrar). */
    public static final class SesionAbierta {
        public final String paquete;
        public final long inicio;
        public final Set<String> actividades;
        /** Instante en que se quedo sin actividades, pendiente de confirmar el hueco; SIN_PAUSA si no. */
        public final long pausa;

        public SesionAbierta(String paquete, long inicio, Collection<String> actividades, long pausa) {
            this.paquete = paquete;
            this.inicio = inicio;
            this.actividades = Collections.unmodifiableSet(new LinkedHashSet<>(actividades));
            this.pausa = pausa;
        }

        /** Hasta donde cuenta si se mira en el instante ahora. */
        public long finProvisional(long ahora) { return pausa != SIN_PAUSA ? Math.min(pausa, ahora) : ahora; }

        public String actividadesTexto() {
            StringBuilder sb = new StringBuilder();
            for (String a : actividades) { if (sb.length() > 0) sb.append('\n'); sb.append(a); }
            return sb.toString();
        }

        public static List<String> actividadesDe(String texto) {
            return texto == null || texto.isEmpty() ? Collections.<String>emptyList() : Arrays.asList(texto.split("\n"));
        }

        @Override public String toString() { return paquete + "@" + inicio + actividades + (pausa != SIN_PAUSA ? " pausa=" + pausa : ""); }
    }

    /** Sesion cerrada de un paquete observado, ya recortada a su fecha de alta. */
    public static final class SesionCerrada {
        public final String paquete;
        public final Intervalo intervalo;
        public final Cierre cierre;

        public SesionCerrada(String paquete, Intervalo intervalo, Cierre cierre) {
            this.paquete = paquete;
            this.intervalo = intervalo;
            this.cierre = cierre;
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof SesionCerrada)) return false;
            SesionCerrada s = (SesionCerrada) o;
            return s.paquete.equals(paquete) && s.intervalo.equals(intervalo) && s.cierre == cierre;
        }

        @Override public int hashCode() { return paquete.hashCode() * 31 + intervalo.hashCode(); }

        @Override public String toString() { return paquete + " " + intervalo + " " + cierre; }
    }

    private static final class Sesion {
        final long inicio;
        final Set<String> actividades = new LinkedHashSet<>();
        long pausa = SIN_PAUSA;
        Sesion(long inicio) { this.inicio = inicio; }
    }

    private final Map<String, Long> observadas;
    private final Map<String, Sesion> abiertas = new TreeMap<>();
    private final List<SesionCerrada> cerradas = new ArrayList<>();
    private long latido;

    /**
     * @param observadas paquete -> instante de alta (wall); solo estos emiten intervalos
     * @param latido     ultimo latido guardado (wall), o SIN_PAUSA si no hay
     * @param abiertas   sesiones abiertas guardadas
     */
    public ReconstructorSesiones(Map<String, Long> observadas, long latido, Collection<SesionAbierta> abiertas) {
        this.observadas = new HashMap<>(observadas);
        this.latido = latido;
        if (abiertas != null) for (SesionAbierta a : abiertas) {
            Sesion s = new Sesion(a.inicio);
            s.actividades.addAll(a.actividades);
            s.pausa = a.pausa;
            this.abiertas.put(a.paquete, s);
        }
    }

    public void ponerLatido(long wall) { latido = wall; }

    public long latido() { return latido; }

    public void procesar(EventoUso e) {
        cerrarPausasVencidas(e.ts);
        switch (e.tipo) {
            case RESUMED: {
                Sesion s = abiertas.get(e.paquete);
                if (s == null) { s = new Sesion(e.ts); abiertas.put(e.paquete, s); }
                s.actividades.add(e.clase);
                s.pausa = SIN_PAUSA;
                break;
            }
            case PAUSED:
            case STOPPED: {
                Sesion s = abiertas.get(e.paquete);
                if (s == null || !s.actividades.remove(e.clase)) break;
                if (s.actividades.isEmpty() && s.pausa == SIN_PAUSA) s.pausa = e.ts;
                break;
            }
            case PANTALLA_APAGADA:
                cerrarTodo(e.ts, Cierre.PANTALLA);
                break;
            case APAGADO:
                cerrarTodo(e.ts, Cierre.APAGADO);
                break;
            case ARRANQUE:
                cerrarAnterioresA(e.ts);
                break;
            default:
                break;
        }
    }

    /** Cierra las pausas cuyo hueco ya alcanzo HUECO_MS. Llamar al final de cada lote con el instante de la consulta. */
    public void finalizar(long ahora) { cerrarPausasVencidas(ahora); }

    /**
     * Cierra en el ultimo latido las sesiones que empezaron antes de un arranque (DEVICE_STARTUP, o respaldo cuando
     * se detecta el reinicio por otra via). Nunca cierra despues del arranque ni antes del inicio.
     */
    public void cerrarAnterioresA(long arranque) {
        for (Iterator<Map.Entry<String, Sesion>> it = abiertas.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Sesion> en = it.next();
            Sesion s = en.getValue();
            if (s.inicio >= arranque) continue;
            it.remove();
            if (s.pausa != SIN_PAUSA) emitir(en.getKey(), s.inicio, s.pausa, Cierre.PAUSA);
            else emitir(en.getKey(), s.inicio, Math.max(s.inicio, Math.min(latido, arranque)), Cierre.LATIDO);
        }
    }

    /** Devuelve las sesiones cerradas desde la ultima llamada y las olvida. */
    public List<SesionCerrada> tomarCerradas() {
        List<SesionCerrada> r = new ArrayList<>(cerradas);
        cerradas.clear();
        return r;
    }

    public List<SesionAbierta> abiertas() {
        List<SesionAbierta> r = new ArrayList<>();
        for (Map.Entry<String, Sesion> en : abiertas.entrySet())
            r.add(new SesionAbierta(en.getKey(), en.getValue().inicio, en.getValue().actividades, en.getValue().pausa));
        return r;
    }

    /** true si algun paquete observado sigue en primer plano (sin pausa pendiente): entonces hace falta latido. */
    public boolean hayObservadaEnPrimerPlano() {
        for (Map.Entry<String, Sesion> en : abiertas.entrySet())
            if (observadas.containsKey(en.getKey()) && en.getValue().pausa == SIN_PAUSA) return true;
        return false;
    }

    private void cerrarPausasVencidas(long ahora) {
        for (Iterator<Map.Entry<String, Sesion>> it = abiertas.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Sesion> en = it.next();
            Sesion s = en.getValue();
            if (s.pausa != SIN_PAUSA && ahora - s.pausa >= HUECO_MS) {
                it.remove();
                emitir(en.getKey(), s.inicio, s.pausa, Cierre.PAUSA);
            }
        }
    }

    private void cerrarTodo(long ts, Cierre cierre) {
        for (Map.Entry<String, Sesion> en : abiertas.entrySet()) {
            Sesion s = en.getValue();
            if (s.pausa != SIN_PAUSA) emitir(en.getKey(), s.inicio, Math.min(s.pausa, ts), Cierre.PAUSA);
            else emitir(en.getKey(), s.inicio, Math.max(s.inicio, ts), cierre);
        }
        abiertas.clear();
    }

    private void emitir(String paquete, long inicio, long fin, Cierre cierre) {
        Long desde = observadas.get(paquete);
        if (desde == null) return;
        Intervalo i = new Intervalo(inicio, Math.max(inicio, fin)).recortar(desde, Long.MAX_VALUE);
        if (i != null) cerradas.add(new SesionCerrada(paquete, i, cierre));
    }
}
