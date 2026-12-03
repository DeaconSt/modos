package com.gordillo.modos.engine;

import java.util.Collection;

/**
 * Cuando toca la siguiente consulta del contador (R14: coste minimo en reposo).
 *
 *  - Una app contada en primer plano con la pantalla encendida: cada RAPIDA_MS (aviso y bloqueo se detectan en <= 5 s).
 *  - Pantalla encendida sin nada contado delante: cada REPOSO_MS, pero nunca mas tarde de lo que le falta a un ciclo
 *    disponible para su aviso o su bloqueo (con un minimo de RAPIDA_MS), para que no se detecten tarde.
 *  - Pantalla apagada: nada puede estar en primer plano. Solo se consulta mientras quede una sesion contada abierta
 *    (para cerrarla) y cuando vence la espera de un ciclo bloqueado (desbloqueo). Si no, SIN_CONSULTA hasta encenderla.
 *
 * Las sesiones salen de las marcas de tiempo de los eventos, asi que la cadencia no cambia lo que se cuenta;
 * solo el retraso con que se detecta.
 */
public final class Cadencia {
    public static final long RAPIDA_MS = 5000, REPOSO_MS = 15000, SIN_CONSULTA = -1;
    public static final long SIN_LIMITE_DELANTE = -1;
    /** Margen tras el fin de una espera para que el desbloqueo ya se cumpla al consultar. */
    static final long MARGEN_MS = 50;

    private Cadencia() {}

    /**
     * @param pantalla        pantalla encendida (interactiva)
     * @param contadaDelante  hay una sesion contada abierta y sin pausa
     * @return ms hasta la siguiente consulta, o SIN_CONSULTA
     */
    public static long siguiente(boolean pantalla, boolean contadaDelante, Collection<Ciclo> ciclos, Reloj ahora) {
        return siguiente(pantalla, contadaDelante, ciclos, ahora, SIN_LIMITE_DELANTE);
    }

    /**
     * Igual, pero con lo que le queda a la restringida de delante hasta su limite (D20): la consulta se hace justo
     * en el instante calculado del bloqueo (+ MARGEN_MS) si llega antes que la cadencia rapida, para que el bloqueo
     * real se aplique en menos de 1 s.
     *
     * @param restanteDelante ms hasta el limite de la restringida en primer plano, o SIN_LIMITE_DELANTE
     */
    public static long siguiente(boolean pantalla, boolean contadaDelante, Collection<Ciclo> ciclos, Reloj ahora,
                                 long restanteDelante) {
        if (contadaDelante) {
            if (!pantalla) return REPOSO_MS;
            if (restanteDelante >= 0) return Math.min(RAPIDA_MS, restanteDelante + MARGEN_MS);
            return RAPIDA_MS;
        }
        long d = pantalla ? REPOSO_MS : SIN_CONSULTA;
        if (ciclos != null) for (Ciclo c : ciclos) {
            long hasta;
            if (c.estado == Ciclo.Estado.BLOQUEADO) {
                hasta = c.esperaRestante(ahora) + MARGEN_MS;
            } else {
                if (!pantalla) continue;
                long falta = Math.max(0, c.config.limiteMs - c.consumo);
                long alAviso = c.avisado ? falta : falta - MotorCiclos.umbralAviso(c.config);
                hasta = Math.max(RAPIDA_MS, alAviso);
            }
            d = d == SIN_CONSULTA ? hasta : Math.min(d, hasta);
        }
        return d;
    }
}
