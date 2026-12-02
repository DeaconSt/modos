package com.gordillo.modos.engine;

import static com.gordillo.modos.engine.Ejecutor.cierto;
import static com.gordillo.modos.engine.Ejecutor.igual;
import static com.gordillo.modos.engine.Ejecutor.lanza;

public final class IntervaloPruebas {
    public static void pruebaDuracion() {
        igual(5000L, new Intervalo(1000, 6000).duracion());
        cierto(new Intervalo(7, 7).vacio(), "intervalo de duracion 0 es vacio");
    }

    public static void pruebaNoAceptaFinAnterior() {
        lanza(IllegalArgumentException.class, () -> new Intervalo(10, 5));
    }

    public static void pruebaRecortarDentro() {
        igual(new Intervalo(100, 200), new Intervalo(100, 200).recortar(0, 1000));
    }

    public static void pruebaRecortarParcial() {
        // Sesion que empieza antes del ciclo: solo cuenta desde el inicio del ciclo
        igual(new Intervalo(150, 200), new Intervalo(100, 200).recortar(150, 1000));
        // Sesion que sigue despues del bloqueo: solo cuenta hasta el bloqueo
        igual(new Intervalo(100, 120), new Intervalo(100, 200).recortar(0, 120));
    }

    public static void pruebaRecortarSinSolape() {
        igual(null, new Intervalo(100, 200).recortar(200, 300));   // [a,b) no incluye b
        igual(null, new Intervalo(100, 200).recortar(0, 100));
        igual(0L, new Intervalo(100, 200).solape(300, 400));
    }

    public static void pruebaSolape() {
        igual(50L, new Intervalo(100, 200).solape(150, 400));
    }
}
