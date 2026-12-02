package com.gordillo.modos.engine;

import java.util.Map;
import java.util.Set;

/**
 * Validacion de los cambios de configuracion (BUSINESS_RULES §4). Devuelve null si el cambio es valido o el motivo
 * del rechazo. Los cambios validos se aplican en el siguiente ciclo (D4); aun asi, durante un bloqueo se rechaza
 * quitar la app y bajar o quitar objetivos de sus reglas, para no crear la expectativa de evasion.
 */
public final class Configuracion {
    private Configuracion() {}

    /** Alta o cambio de una app restringida (limite, espera y reglas). */
    public static String validarRestringida(ConfigRestringida nueva, Map<String, ConfigRestringida> actual,
                                            Set<String> habitos, Map<String, Ciclo> ciclos) {
        if (habitos.contains(nueva.paquete)) return nueva.paquete + " es una app de habito: no puede ser restringida";
        for (Map.Entry<String, Long> r : nueva.reglas.entrySet()) {
            if (!habitos.contains(r.getKey())) return r.getKey() + " no esta en el catalogo de habitos";
            if (r.getValue() == null || r.getValue() <= 0) return "el objetivo de " + r.getKey() + " debe ser > 0";
        }
        ConfigRestringida antes = actual.get(nueva.paquete);
        if (antes != null && bloqueada(nueva.paquete, ciclos)) {
            for (Map.Entry<String, Long> r : antes.reglas.entrySet()) {
                Long n = nueva.reglas.get(r.getKey());
                if (n == null) return "bloqueo activo: no se puede quitar la regla de " + r.getKey();
                if (n < r.getValue()) return "bloqueo activo: no se puede bajar el objetivo de " + r.getKey();
            }
        }
        return null;
    }

    public static String validarQuitarRestringida(String paquete, Map<String, Ciclo> ciclos) {
        return bloqueada(paquete, ciclos) ? "bloqueo activo: no se puede quitar " + paquete + " de la lista" : null;
    }

    public static String validarHabito(String paquete, Map<String, ConfigRestringida> actual) {
        return actual.containsKey(paquete) ? paquete + " es una app restringida: no puede ser habito" : null;
    }

    /** Quitar un habito del catalogo quita sus reglas: se rechaza si alguna app bloqueada lo usa. */
    public static String validarQuitarHabito(String habito, Map<String, ConfigRestringida> actual, Map<String, Ciclo> ciclos) {
        for (ConfigRestringida c : actual.values())
            if (c.reglas.containsKey(habito) && bloqueada(c.paquete, ciclos))
                return "bloqueo activo de " + c.paquete + ": no se puede quitar el habito " + habito;
        return null;
    }

    private static boolean bloqueada(String paquete, Map<String, Ciclo> ciclos) {
        Ciclo c = ciclos.get(paquete);
        return c != null && c.estado == Ciclo.Estado.BLOQUEADO;
    }
}
