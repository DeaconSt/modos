package com.gordillo.modos.engine;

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

    @Override public String toString() {
        return paquete + "#" + numero + " " + estado + " inicio=" + inicio + " consumo=" + consumo
                + (bloqueadoEn != NUNCA ? " bloqueadoEn=" + bloqueadoEn : "");
    }
}
