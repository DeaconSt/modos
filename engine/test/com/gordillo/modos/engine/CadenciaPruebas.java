package com.gordillo.modos.engine;

import static com.gordillo.modos.engine.Ejecutor.igual;
import static com.gordillo.modos.engine.MotorCiclosPruebas.MIN;
import static com.gordillo.modos.engine.MotorCiclosPruebas.TIKTOK;
import static com.gordillo.modos.engine.MotorCiclosPruebas.r;

import java.util.Collections;
import java.util.List;

/** Cadencia del contador (R14): rapida solo con algo contado delante, nada con la pantalla apagada y sin pendientes. */
public final class CadenciaPruebas {
    static Ciclo disponible(long limite, long consumo, boolean avisado) {
        Ciclo c = new Ciclo(TIKTOK, 1, r(0).wall, new ConfigRestringida(TIKTOK, limite, 3 * MIN, null));
        c.consumo = consumo;
        c.avisado = avisado;
        return c;
    }

    static List<Ciclo> uno(Ciclo c) { return Collections.singletonList(c); }

    public static void pruebaContadaDelanteRapidaConPantalla() {
        igual(Cadencia.RAPIDA_MS, Cadencia.siguiente(true, true, null, r(0)));
        igual(Cadencia.REPOSO_MS, Cadencia.siguiente(false, true, null, r(0)));
    }

    public static void pruebaSinNadaReposoOSinConsulta() {
        igual(Cadencia.REPOSO_MS, Cadencia.siguiente(true, false, null, r(0)));
        igual(Cadencia.SIN_CONSULTA, Cadencia.siguiente(false, false, null, r(0)));
        // Ciclo disponible lejos del aviso: no adelanta nada
        igual(Cadencia.REPOSO_MS, Cadencia.siguiente(true, false, uno(disponible(25 * MIN, 0, false)), r(0)));
        // Con la pantalla apagada un ciclo disponible no despierta al contador
        igual(Cadencia.SIN_CONSULTA, Cadencia.siguiente(false, false, uno(disponible(25 * MIN, 0, false)), r(0)));
    }

    public static void pruebaCercaDelAvisoNoSeRetrasa() {
        // Limite 25 min, aviso a 2 min del final: con 23 min - 9 s consumidos quedan 9 s para el aviso
        igual(9000L, Cadencia.siguiente(true, false, uno(disponible(25 * MIN, 23 * MIN - 9000, false)), r(0)));
        // Ya avisado: cuenta hasta el bloqueo (12 s)
        igual(12000L, Cadencia.siguiente(true, false, uno(disponible(25 * MIN, 25 * MIN - 12000, true)), r(0)));
        // Nunca por debajo de la cadencia rapida
        igual(Cadencia.RAPIDA_MS, Cadencia.siguiente(true, false, uno(disponible(25 * MIN, 25 * MIN - 1000, true)), r(0)));
    }

    public static void pruebaBloqueadoDespiertaAlFinDeLaEspera() {
        Ciclo c = disponible(MIN, MIN, true);
        c.estado = Ciclo.Estado.BLOQUEADO;
        c.bloqueadoEn = r(0).wall;
        c.ancla = r(0);
        // Espera de 3 min; pasado 1 min quedan 2 min (+ margen), tambien con la pantalla apagada
        igual(2 * MIN + Cadencia.MARGEN_MS, Cadencia.siguiente(false, false, uno(c), r(MIN)));
        // Con la pantalla encendida manda el reposo si es menor
        igual(Cadencia.REPOSO_MS, Cadencia.siguiente(true, false, uno(c), r(MIN)));
        // Espera ya cumplida: consulta enseguida
        igual(Cadencia.MARGEN_MS, Cadencia.siguiente(false, false, uno(c), r(4 * MIN)));
    }
}
