package com.gordillo.modos.engine;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Ciclo en curso de una app restringida (BUSINESS_RULES §2). Solo lo modifica MotorCiclos; los campos son publicos
 * para guardarlo y cargarlo tal cual.
 *
 * La espera se mide desde el instante de bloqueo con un ancla (Reloj) y una base acumulada:
 *   transcurrido = esperaBase + (elapsed actual - ancla.elapsed)   mientras siga el mismo arranque.
 * Al cambiar de arranque la base absorbe lo transcurrido y el ancla pasa al nuevo arranque (MotorCiclos.cambioDeArranque).
 */
public final class Ciclo {
    public enum Estado { DISPONIBLE, BLOQUEADO }

    public static final long NUNCA = -1;

    public final String paquete;
    public int numero;
    public Estado estado = Estado.DISPONIBLE;
    /** Inicio del ciclo (wall): alta de la app o instante de desbloqueo del ciclo anterior. */
    public long inicio;
    /** Uso confirmado en este ciclo (ms); al bloquear vale exactamente el limite. */
    public long consumo;
    /** Ya se dio el aviso de poco tiempo en este ciclo. */
    public boolean avisado;
    /** Instante calculado en que se cruzo el limite (wall), o NUNCA. */
    public long bloqueadoEn = NUNCA;
    public Reloj ancla;
    public long esperaBase;
    /** Configuracion congelada para este ciclo. */
    public ConfigRestringida config;
    /** Progreso confirmado de cada habito durante el bloqueo (habito -> ms). Vacio fuera del bloqueo. */
    public final Map<String, Long> progreso = new TreeMap<>();
    /** Reglas cuyo cumplimiento ya se anuncio en este bloqueo (tambien las cumplidas con una sesion abierta). */
    public final Set<String> cumplidas = new TreeSet<>();

    public Ciclo(String paquete, int numero, long inicio, ConfigRestringida config) {
        this.paquete = paquete;
        this.numero = numero;
        this.inicio = inicio;
        this.config = config;
    }

    /** Ms de espera transcurridos desde el bloqueo, leidos en ahora (0 si no esta bloqueado). */
    public long esperaTranscurrida(Reloj ahora) {
        if (estado != Estado.BLOQUEADO || ancla == null) return 0;
        return esperaBase + (ahora.boot == ancla.boot ? Math.max(0, ahora.elapsed - ancla.elapsed) : 0);
    }

    public long esperaRestante(Reloj ahora) { return Math.max(0, config.esperaMs - esperaTranscurrida(ahora)); }

    /** Progreso confirmado de un habito en este bloqueo (ms). */
    public long progreso(String habito) { Long p = progreso.get(habito); return p == null ? 0 : p; }

    /** Progreso como texto "habito=ms" por linea, para guardarlo con el ciclo. */
    public String progresoTexto() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Long> e : progreso.entrySet()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    public void progresoDe(String texto) {
        progreso.clear();
        progreso.putAll(ConfigRestringida.reglasDe(texto));
    }

    public String cumplidasTexto() {
        StringBuilder sb = new StringBuilder();
        for (String h : cumplidas) { if (sb.length() > 0) sb.append('\n'); sb.append(h); }
        return sb.toString();
    }

    public void cumplidasDe(String texto) {
        cumplidas.clear();
        if (texto != null && !texto.isEmpty()) for (String h : texto.split("\n")) if (!h.isEmpty()) cumplidas.add(h);
    }

    @Override public String toString() {
        return paquete + "#" + numero + " " + estado + " inicio=" + inicio + " consumo=" + consumo
                + (bloqueadoEn != NUNCA ? " bloqueadoEn=" + bloqueadoEn : "");
    }
}
