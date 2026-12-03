package com.gordillo.modos.engine;

import static com.gordillo.modos.engine.Ejecutor.cierto;
import static com.gordillo.modos.engine.Ejecutor.igual;
import static com.gordillo.modos.engine.MotorCiclosPruebas.H;
import static com.gordillo.modos.engine.MotorCiclosPruebas.INSTAGRAM;
import static com.gordillo.modos.engine.MotorCiclosPruebas.LECTURA;
import static com.gordillo.modos.engine.MotorCiclosPruebas.MIN;
import static com.gordillo.modos.engine.MotorCiclosPruebas.TIKTOK;
import static com.gordillo.modos.engine.MotorCiclosPruebas.c;
import static com.gordillo.modos.engine.MotorCiclosPruebas.iv;
import static com.gordillo.modos.engine.MotorCiclosPruebas.motor;
import static com.gordillo.modos.engine.MotorCiclosPruebas.r;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Fase 5: instantanea para el bloqueo real (D19, D7), cadencia en el instante del limite (D20) y protegidas (D27). */
public final class BloqueoPruebas {
    static final List<String> AMBAS = Arrays.asList(TIKTOK, INSTAGRAM);

    /** TikTok (25 min / 4 h) bloqueado en el minuto 25. */
    static MotorCiclos tiktokBloqueado() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 30 * MIN), r(30 * MIN));
        m.tomarTransiciones();
        return m;
    }

    public static void pruebaSoloLasBloqueadasConSuFinDeEspera() {
        MotorCiclos m = tiktokBloqueado();
        Instantanea i = Instantanea.de(m.ciclos().values(), AMBAS, null, false, r(30 * MIN));
        cierto(i.bloqueada(TIKTOK), "TikTok bloqueada");
        cierto(!i.bloqueada(INSTAGRAM), "Instagram sigue disponible");
        Instantanea.App a = i.app(TIKTOK);
        igual(Instantanea.Motivo.LIMITE, a.motivo);
        igual(c(m, TIKTOK).bloqueadoEn, a.bloqueadoEn);
        // Bloqueo en el minuto 25, espera de 4 h: visto en el minuto 30 quedan 3 h 55 min
        igual(4 * H - 5 * MIN, a.esperaRestante(r(30 * MIN).elapsed));
        igual(0L, a.esperaRestante(r(25 * MIN + 4 * H + 1).elapsed));
        igual(30 * MIN, a.reglas.get(LECTURA));
        igual(0L, a.progreso(LECTURA));
    }

    public static void pruebaMismoEstadoEnOtroMomentoEsIgual() {
        MotorCiclos m = tiktokBloqueado();
        Instantanea a = Instantanea.de(m.ciclos().values(), AMBAS, null, false, r(30 * MIN));
        Instantanea b = Instantanea.de(m.ciclos().values(), AMBAS, null, false, r(31 * MIN));
        igual(a, b);   // el fin de la espera en elapsed no cambia: no se vuelve a publicar
        // Con progreso de un habito ya no es igual (la superposicion lo muestra)
        m.aplicarCerrado(LECTURA, iv(32 * MIN, 42 * MIN), r(42 * MIN));
        Instantanea d = Instantanea.de(m.ciclos().values(), AMBAS, null, false, r(42 * MIN));
        cierto(!a.equals(d), "el progreso cambia la instantanea");
        igual(10 * MIN, d.app(TIKTOK).progreso(LECTURA));
    }

    public static void pruebaSinAccesoAUsoTodasBloqueadas() {
        // D7: sin datos de uso no se puede contar; tambien una restringida que aun no tiene ciclo
        MotorCiclos m = motor();
        Instantanea i = Instantanea.de(m.ciclos().values(), Arrays.asList(TIKTOK, INSTAGRAM, "nueva"), null, true, r(0));
        cierto(i.sinUso, "sin uso");
        igual(3, i.bloqueadas.size());
        igual(Instantanea.Motivo.SIN_USO, i.app("nueva").motivo);
        igual(Instantanea.SIN_FIN, i.app(TIKTOK).esperaRestante(r(0).elapsed));
    }

    public static void pruebaDelanteSoloRestringidas() {
        MotorCiclos m = tiktokBloqueado();
        Instantanea i = Instantanea.de(m.ciclos().values(), AMBAS, Arrays.asList(TIKTOK, LECTURA), false, r(30 * MIN));
        igual(Collections.singleton(TIKTOK), i.delante);
        igual(Collections.singleton(TIKTOK), i.bloqueadasDelante());
        Instantanea j = Instantanea.de(m.ciclos().values(), AMBAS, Collections.singletonList(INSTAGRAM), false, r(30 * MIN));
        cierto(j.bloqueadasDelante().isEmpty(), "Instagram delante no esta bloqueada");
        cierto(!i.equals(j), "lo de delante cambia la instantanea");
    }

    public static void pruebaDesbloqueoLaQuita() {
        MotorCiclos m = tiktokBloqueado();
        m.avanzar(r(25 * MIN + 4 * H));
        cierto(Instantanea.de(m.ciclos().values(), AMBAS, null, false, r(25 * MIN + 4 * H)).bloqueadas.isEmpty(), "sin bloqueadas");
        igual(Instantanea.VACIA, Instantanea.de(null, AMBAS, null, false, r(0)));
    }

    public static void pruebaCadenciaEnElInstanteDelLimite() {
        // D20: con la restringida delante y 1,2 s para su limite, la consulta va al instante calculado + margen
        igual(1200 + Cadencia.MARGEN_MS, Cadencia.siguiente(true, true, null, r(0), 1200));
        igual(Cadencia.MARGEN_MS, Cadencia.siguiente(true, true, null, r(0), 0));
        // Lejos del limite manda la cadencia rapida
        igual(Cadencia.RAPIDA_MS, Cadencia.siguiente(true, true, null, r(0), 10 * MIN));
        igual(Cadencia.RAPIDA_MS, Cadencia.siguiente(true, true, null, r(0), Cadencia.SIN_LIMITE_DELANTE));
        // Con la pantalla apagada no hay nada que bloquear deprisa
        igual(Cadencia.REPOSO_MS, Cadencia.siguiente(false, true, null, r(0), 1200));
    }

    public static void pruebaProtegidasNoSePuedenRestringir() {
        Set<String> protegidas = new HashSet<>(Arrays.asList("com.gordillo.modos", "com.android.systemui", "escritorio"));
        cierto(Configuracion.validarNoProtegida("escritorio", protegidas) != null, "escritorio rechazado");
        cierto(Configuracion.validarNoProtegida("com.gordillo.modos", protegidas) != null, "Modos rechazada");
        igual(null, Configuracion.validarNoProtegida(TIKTOK, protegidas));
        igual(null, Configuracion.validarNoProtegida("com.android.settings", protegidas));   // Ajustes si (D27)
        igual(null, Configuracion.validarNoProtegida(TIKTOK, null));
    }
}
