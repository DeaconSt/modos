package com.gordillo.modos.engine;

import static com.gordillo.modos.engine.Ejecutor.cierto;
import static com.gordillo.modos.engine.Ejecutor.igual;
import static com.gordillo.modos.engine.MotorCiclosPruebas.H;
import static com.gordillo.modos.engine.MotorCiclosPruebas.MIN;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TimeZone;

/** Fase 6: textos de tiempo (Formato), rangos de la interfaz (D34) y apagar sin bloqueos (D35). */
public final class InterfazPruebas {
    static final TimeZone BOGOTA = TimeZone.getTimeZone("America/Bogota");

    public static void pruebaDuraciones() {
        igual("0 min", Formato.duracion(0));
        igual("45 s", Formato.duracion(45_000));
        igual("1 s", Formato.duracion(1));
        igual("25 min", Formato.duracion(25 * MIN));
        igual("26 min", Formato.duracion(25 * MIN + 1));
        igual("1 h", Formato.duracion(H));
        igual("1 h 30 min", Formato.duracion(90 * MIN));
        igual("24 h", Formato.duracion(24 * H));
    }

    public static void pruebaUsadoRedondeaHaciaAbajo() {
        igual("0 min", Formato.usado(0));
        igual("59 s", Formato.usado(59_999));
        igual("12 min", Formato.usado(12 * MIN + 59_999));
        igual("1 h 5 min", Formato.usado(65 * MIN));
    }

    public static void pruebaCuentaAtras() {
        igual("0:00", Formato.cuentaAtras(0));
        igual("0:01", Formato.cuentaAtras(1));
        igual("4:05", Formato.cuentaAtras(4 * MIN + 5_000));
        igual("1:02:05", Formato.cuentaAtras(H + 2 * MIN + 5_000));
    }

    public static void pruebaHoraHoyMananaYOtroDia() {
        long hoy1840;
        java.util.Calendar c = java.util.Calendar.getInstance(BOGOTA);
        c.clear();
        c.set(2026, java.util.Calendar.DECEMBER, 3, 18, 40, 0);
        hoy1840 = c.getTimeInMillis();
        long ahora = hoy1840 - 3 * H;
        igual("18:40", Formato.hora(hoy1840, ahora, BOGOTA));
        igual("mañana 02:05", Formato.hora(hoy1840 + 7 * H + 25 * MIN, ahora, BOGOTA));
        igual("05/12 18:40", Formato.hora(hoy1840 + 48 * H, ahora, BOGOTA));
    }

    public static void pruebaFraccion() {
        igual(0.5f, Formato.fraccion(5, 10));
        igual(1f, Formato.fraccion(20, 10));
        igual(0f, Formato.fraccion(-1, 10));
        igual(1f, Formato.fraccion(0, 0));
    }

    static ConfigRestringida conf(long limite, long espera, Map<String, Long> reglas) {
        return new ConfigRestringida("app", limite, espera, reglas);
    }

    public static void pruebaRangosD34() {
        Map<String, Long> sin = Collections.emptyMap();
        igual(null, Configuracion.validarRangos(conf(MIN, MIN, sin)));
        igual(null, Configuracion.validarRangos(conf(12 * H, 24 * H, sin)));
        cierto(Configuracion.validarRangos(conf(30_000, 10 * MIN, sin)) != null, "limite < 1 min rechazado");
        cierto(Configuracion.validarRangos(conf(12 * H + 1, 10 * MIN, sin)) != null, "limite > 12 h rechazado");
        cierto(Configuracion.validarRangos(conf(10 * MIN, 59_000, sin)) != null, "espera < 1 min rechazada");
        cierto(Configuracion.validarRangos(conf(10 * MIN, 24 * H + 1, sin)) != null, "espera > 24 h rechazada");
        Map<String, Long> r = new LinkedHashMap<>();
        r.put("lectura", 4 * H);
        igual(null, Configuracion.validarRangos(conf(10 * MIN, H, r)));
        r.put("lectura", 30_000L);
        cierto(Configuracion.validarRangos(conf(10 * MIN, H, r)) != null, "objetivo < 1 min rechazado");
    }

    public static void pruebaApagarSoloSinBloqueosD35() {
        MotorCiclos m = MotorCiclosPruebas.motor();
        Map<String, Ciclo> ciclos = new HashMap<>(m.ciclos());
        igual(null, Configuracion.validarApagar(ciclos));
        m.aplicarCerrado(MotorCiclosPruebas.TIKTOK, MotorCiclosPruebas.iv(0, 30 * MIN), MotorCiclosPruebas.r(30 * MIN));
        ciclos = new HashMap<>(m.ciclos());
        cierto(Configuracion.validarApagar(ciclos) != null, "con TikTok bloqueada se rechaza");
    }
}
