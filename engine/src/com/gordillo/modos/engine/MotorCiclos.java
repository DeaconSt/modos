package com.gordillo.modos.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Ciclos por app restringida (BUSINESS_RULES §2, §4, §6). Puro y determinista: recibe intervalos de uso,
 * configuracion y lecturas del reloj; devuelve el estado de cada ciclo y las transiciones.
 *
 *  - DISPONIBLE: cada intervalo en primer plano (recortado al inicio del ciclo) suma al consumo.
 *  - Al alcanzar el limite: BLOQUEADO en el instante CALCULADO (inicio del tramo + lo que faltaba), no en el de
 *    deteccion; el uso por encima del limite no pasa al ciclo siguiente.
 *  - Desbloqueo al cumplirse la espera (los habitos llegan en la fase 4). Ciclo nuevo: consumo 0 y se congela la
 *    configuracion deseada en ese momento (D4: todo cambio se aplica en el ciclo siguiente).
 *  - La espera se mide con el reloj monotonico dentro de un arranque y con el de pared entre arranques (D3).
 *  - Aviso (D11) cuando quedan AVISO_MS (o la mitad del limite si es menor).
 *
 * Los intervalos cerrados confirman consumo; la sesion abierta (aplicarAbierto) solo puede provocar el aviso o el
 * bloqueo, que se confirma en el instante calculado. Asi la sesion abierta nunca se cuenta dos veces.
 * Cada app tiene su propio ciclo: nada de una app modifica el estado de otra.
 */
public final class MotorCiclos {
    public static final long AVISO_MS = 120000;

    private final Map<String, Ciclo> ciclos = new TreeMap<>();
    private final Map<String, ConfigRestringida> deseada;
    private final List<Transicion> transiciones = new ArrayList<>();

    /**
     * @param ciclos  ciclos guardados
     * @param deseada configuracion deseada actual (paquete -> config); se congela al empezar cada ciclo
     */
    public MotorCiclos(Collection<Ciclo> ciclos, Map<String, ConfigRestringida> deseada) {
        if (ciclos != null) for (Ciclo c : ciclos) this.ciclos.put(c.paquete, c);
        this.deseada = new LinkedHashMap<>(deseada);
    }

    /** Crea el ciclo de las apps nuevas, empezando en su alta (D5), y retira el de las apps quitadas. */
    public void sincronizar(Map<String, Long> altas, Reloj ahora) {
        for (Map.Entry<String, ConfigRestringida> e : deseada.entrySet()) {
            if (ciclos.containsKey(e.getKey())) continue;
            Long alta = altas.get(e.getKey());
            Ciclo c = new Ciclo(e.getKey(), 1, alta != null ? alta : ahora.wall, e.getValue());
            ciclos.put(c.paquete, c);
            transicion(c, Transicion.Tipo.ALTA, c.inicio, c.config.toString());
        }
        for (Iterator<Ciclo> it = ciclos.values().iterator(); it.hasNext(); ) {
            Ciclo c = it.next();
            if (deseada.containsKey(c.paquete)) continue;
            it.remove();
            transicion(c, Transicion.Tipo.BAJA, ahora.wall, "estado=" + c.estado + " consumo=" + c.consumo);
        }
    }

    /**
     * Tras un reinicio: la espera de los ciclos bloqueados suma lo que siguio corriendo en el arranque anterior
     * (hasta la ultima lectura conocida, con el reloj monotonico) y el tiempo apagado (reloj de pared hasta el
     * arranque actual). Despues el ancla pasa al arranque actual.
     *
     * @param ultimo ultima lectura guardada del arranque anterior (puede ser null)
     */
    public void cambioDeArranque(Reloj ultimo, Reloj ahora) {
        for (Ciclo c : ciclos.values()) {
            if (c.estado != Ciclo.Estado.BLOQUEADO || c.ancla == null || c.ancla.boot == ahora.boot) continue;
            long arranque = ahora.arranqueWall();
            if (ultimo != null && ultimo.boot == c.ancla.boot && ultimo.elapsed >= c.ancla.elapsed)
                c.esperaBase += (ultimo.elapsed - c.ancla.elapsed) + Math.max(0, arranque - ultimo.wall);
            else
                c.esperaBase += Math.max(0, arranque - c.ancla.wall);
            c.ancla = new Reloj(arranque, 0, ahora.boot);
        }
    }

    /** Intervalo cerrado en primer plano: confirma consumo. */
    public void aplicarCerrado(String paquete, Intervalo i, Reloj ahora) { consumir(paquete, i, ahora, true); }

    /** Sesion aun abierta [inicio, fin): solo puede dar el aviso o el bloqueo; no confirma consumo. */
    public void aplicarAbierto(String paquete, long inicio, long fin, Reloj ahora) {
        consumir(paquete, new Intervalo(inicio, Math.max(inicio, fin)), ahora, false);
    }

    /** Desbloquea los ciclos cuya espera ya se cumplio. */
    public void avanzar(Reloj ahora) {
        for (Ciclo c : ciclos.values()) if (c.estado == Ciclo.Estado.BLOQUEADO) desbloquearSiToca(c, ahora);
    }

    public Map<String, Ciclo> ciclos() { return ciclos; }

    public List<Transicion> tomarTransiciones() {
        List<Transicion> r = new ArrayList<>(transiciones);
        transiciones.clear();
        return r;
    }

    /** Ms que le quedan a la app en su ciclo, contando la sesion abierta hasta fin (0 si esta bloqueada). */
    public static long restante(Ciclo c, long abiertaDesde, long abiertaHasta) {
        if (c.estado == Ciclo.Estado.BLOQUEADO) return 0;
        long abierta = abiertaDesde < 0 ? 0 : Math.max(0, abiertaHasta - Math.max(abiertaDesde, c.inicio));
        return Math.max(0, c.config.limiteMs - c.consumo - abierta);
    }

    static long umbralAviso(ConfigRestringida cfg) { return Math.min(AVISO_MS, cfg.limiteMs / 2); }

    // ---------- interno ----------

    private void consumir(String paquete, Intervalo i, Reloj ahora, boolean confirmar) {
        Ciclo c = ciclos.get(paquete);
        if (c == null) return;
        Intervalo resto = i;
        while (resto != null && !resto.vacio()) {
            if (c.estado == Ciclo.Estado.BLOQUEADO) {
                // Sin bloqueo real (fase 3) se puede seguir usando la app; lo que caiga despues del desbloqueo
                // cuenta en el ciclo nuevo, lo de durante el bloqueo no cuenta en ninguno.
                if (!desbloquearSiToca(c, ahora)) return;
                continue;
            }
            Intervalo parte = resto.recortar(c.inicio, Long.MAX_VALUE);
            if (parte == null) return;
            long falta = Math.max(0, c.config.limiteMs - c.consumo);
            if (parte.duracion() >= falta) {
                long b = parte.inicio + falta;
                bloquear(c, b, ahora);
                resto = new Intervalo(b, parte.fin);
                continue;
            }
            if (confirmar) c.consumo += parte.duracion();
            long usado = c.consumo + (confirmar ? 0 : parte.duracion());
            long umbral = c.config.limiteMs - umbralAviso(c.config);
            if (!c.avisado && usado >= umbral) {
                c.avisado = true;
                // instante en que se cruzo el umbral dentro de este tramo
                transicion(c, Transicion.Tipo.AVISO, Math.max(parte.inicio, parte.fin - (usado - umbral)),
                        "quedan " + (c.config.limiteMs - usado) + " ms");
            }
            return;
        }
    }

    private void bloquear(Ciclo c, long b, Reloj ahora) {
        c.estado = Ciclo.Estado.BLOQUEADO;
        c.consumo = c.config.limiteMs;
        c.bloqueadoEn = b;
        long arranque = ahora.arranqueWall();
        if (b >= arranque) {
            c.ancla = new Reloj(b, ahora.elapsed - Math.max(0, ahora.wall - b), ahora.boot);
            c.esperaBase = 0;
        } else {
            // El limite se cruzo en un arranque anterior (sesion cerrada por latido tras reiniciar)
            c.ancla = new Reloj(arranque, 0, ahora.boot);
            c.esperaBase = arranque - b;
        }
        transicion(c, Transicion.Tipo.BLOQUEO, b, "limite=" + c.config.limiteMs + " espera=" + c.config.esperaMs);
    }

    /** true si desbloqueo (y entonces c es ya el ciclo nuevo). */
    private boolean desbloquearSiToca(Ciclo c, Reloj ahora) {
        long t = c.esperaTranscurrida(ahora);
        if (t < c.config.esperaMs) return false;
        long u = Math.max(c.bloqueadoEn, ahora.wall - (t - c.config.esperaMs));
        transicion(c, Transicion.Tipo.DESBLOQUEO, u, "causa=espera");
        ConfigRestringida nueva = deseada.get(c.paquete);
        c.numero++;
        c.estado = Ciclo.Estado.DISPONIBLE;
        c.inicio = u;
        c.consumo = 0;
        c.avisado = false;
        c.bloqueadoEn = Ciclo.NUNCA;
        c.ancla = null;
        c.esperaBase = 0;
        if (nueva != null) c.config = nueva;
        return true;
    }

    private void transicion(Ciclo c, Transicion.Tipo t, long wall, String detalle) {
        transiciones.add(new Transicion(c.paquete, c.numero, t, wall, detalle));
    }
}
