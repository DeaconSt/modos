package com.gordillo.modos.engine;

import static com.gordillo.modos.engine.Ejecutor.cierto;
import static com.gordillo.modos.engine.Ejecutor.igual;
import static com.gordillo.modos.engine.MotorCiclosPruebas.EJERCICIO;
import static com.gordillo.modos.engine.MotorCiclosPruebas.H;
import static com.gordillo.modos.engine.MotorCiclosPruebas.INSTAGRAM;
import static com.gordillo.modos.engine.MotorCiclosPruebas.LECTURA;
import static com.gordillo.modos.engine.MotorCiclosPruebas.MEDITACION;
import static com.gordillo.modos.engine.MotorCiclosPruebas.MIN;
import static com.gordillo.modos.engine.MotorCiclosPruebas.T0;
import static com.gordillo.modos.engine.MotorCiclosPruebas.TIKTOK;
import static com.gordillo.modos.engine.MotorCiclosPruebas.c;
import static com.gordillo.modos.engine.MotorCiclosPruebas.configReferencia;
import static com.gordillo.modos.engine.MotorCiclosPruebas.cuantas;
import static com.gordillo.modos.engine.MotorCiclosPruebas.iv;
import static com.gordillo.modos.engine.MotorCiclosPruebas.motor;
import static com.gordillo.modos.engine.MotorCiclosPruebas.r;
import static com.gordillo.modos.engine.MotorCiclosPruebas.reglas;
import static com.gordillo.modos.engine.MotorCiclosPruebas.unica;

import com.gordillo.modos.engine.Ciclo.Estado;
import com.gordillo.modos.engine.Transicion.Tipo;

import java.util.List;
import java.util.Map;

/** Fase 4: habitos y desbloqueo (BUSINESS_RULES §2.4, §3; ejemplos 3, 4 y 5; D12, D15–D18). */
public final class HabitosPruebas {
    /** TikTok bloqueado en T0 + 25 min (sesion de 25 min desde T0). */
    static MotorCiclos tiktokBloqueado() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        igual(Estado.BLOQUEADO, c(m, TIKTOK).estado);
        m.tomarTransiciones();
        return m;
    }

    static final long B = 25 * MIN;   // instante de bloqueo de tiktokBloqueado()

    /** 3. Lectura 30 min y Meditacion 15 min: desbloqueo al completar la ultima, antes de las 4 h. */
    public static void pruebaEjemplo3() {
        MotorCiclos m = tiktokBloqueado();
        m.aplicarCerrado(LECTURA, iv(B + 10 * MIN, B + 40 * MIN), r(B + 40 * MIN));
        Ciclo t = c(m, TIKTOK);
        igual(Estado.BLOQUEADO, t.estado);
        igual(30 * MIN, t.progreso(LECTURA));
        Transicion lectura = unica(m.tomarTransiciones(), Tipo.REGLA_CUMPLIDA);
        igual(T0 + B + 40 * MIN, lectura.wall);
        cierto(lectura.detalle.contains("faltan=" + MEDITACION + "=" + 15 * MIN), lectura.detalle);

        m.aplicarCerrado(MEDITACION, iv(B + 60 * MIN, B + 80 * MIN), r(B + 80 * MIN));
        List<Transicion> tr = m.tomarTransiciones();
        igual(T0 + B + 75 * MIN, unica(tr, Tipo.REGLA_CUMPLIDA).wall);
        Transicion d = unica(tr, Tipo.DESBLOQUEO);
        igual(T0 + B + 75 * MIN, d.wall);   // instante calculado: a los 15 min de meditacion
        igual("causa=habitos", d.detalle);
        igual(Estado.DISPONIBLE, t.estado);
        igual(2, t.numero);
        igual(T0 + B + 75 * MIN, t.inicio);
        igual(0L, t.consumo);
        cierto(t.progreso.isEmpty() && t.cumplidas.isEmpty(), "el ciclo nuevo empieza sin progreso");
    }

    /** 4. TikTok e Instagram bloqueados; 20 min de Lectura: Instagram completa Lectura, TikTok va 20/30. */
    public static void pruebaEjemplo4() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        m.aplicarCerrado(INSTAGRAM, iv(30 * MIN, 70 * MIN), r(70 * MIN));
        igual(Estado.BLOQUEADO, c(m, INSTAGRAM).estado);
        m.tomarTransiciones();
        m.aplicarCerrado(LECTURA, iv(80 * MIN, 100 * MIN), r(100 * MIN));
        igual(20 * MIN, c(m, INSTAGRAM).progreso(LECTURA));
        igual(20 * MIN, c(m, TIKTOK).progreso(LECTURA));
        List<Transicion> tr = m.tomarTransiciones();
        igual(1, cuantas(tr, Tipo.REGLA_CUMPLIDA));   // solo Instagram (20/20); TikTok va 20/30
        igual(INSTAGRAM, unica(tr, Tipo.REGLA_CUMPLIDA).paquete);
        igual(0, cuantas(tr, Tipo.DESBLOQUEO));        // a Instagram le falta Ejercicio
        igual(Estado.BLOQUEADO, c(m, INSTAGRAM).estado);
        igual(Estado.BLOQUEADO, c(m, TIKTOK).estado);
        // Cada una sigue con sus reglas: Ejercicio solo afecta a Instagram
        m.aplicarCerrado(EJERCICIO, iv(110 * MIN, 135 * MIN), r(135 * MIN));
        igual(Estado.DISPONIBLE, c(m, INSTAGRAM).estado);
        igual(T0 + 135 * MIN, unica(m.tomarTransiciones(), Tipo.DESBLOQUEO).wall);
        igual(Estado.BLOQUEADO, c(m, TIKTOK).estado);
        igual(20 * MIN, c(m, TIKTOK).progreso(LECTURA));
    }

    /** 5. Lectura hecha antes del bloqueo no cuenta (tampoco la parte anterior de una sesion que lo cruza). */
    public static void pruebaEjemplo5() {
        MotorCiclos m = motor();
        m.aplicarCerrado(LECTURA, iv(0, 30 * MIN), r(30 * MIN));
        m.aplicarCerrado(TIKTOK, iv(30 * MIN, 55 * MIN), r(55 * MIN));
        Ciclo t = c(m, TIKTOK);
        igual(Estado.BLOQUEADO, t.estado);
        igual(0L, t.progreso(LECTURA));
        // Sesion en pantalla dividida que empieza antes del bloqueo (D15): solo cuenta desde el bloqueo
        MotorCiclos m2 = motor();
        m2.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        m2.aplicarCerrado(LECTURA, iv(20 * MIN, 35 * MIN), r(35 * MIN));
        igual(10 * MIN, c(m2, TIKTOK).progreso(LECTURA));
    }

    /** Despues del desbloqueo por espera el habito ya no cuenta, ni en ese bloqueo ni en el ciclo nuevo. */
    public static void pruebaHabitoTrasLaEsperaNoCuenta() {
        MotorCiclos m = tiktokBloqueado();
        m.aplicarCerrado(LECTURA, iv(B + 4 * H - 5 * MIN, B + 4 * H + 30 * MIN), r(B + 4 * H + 30 * MIN));
        Ciclo t = c(m, TIKTOK);
        igual(5 * MIN, t.progreso(LECTURA));   // solo lo de dentro de la espera
        m.avanzar(r(B + 4 * H + 30 * MIN));
        igual(Estado.DISPONIBLE, t.estado);
        igual("causa=espera", unica(m.tomarTransiciones(), Tipo.DESBLOQUEO).detalle);
        cierto(t.progreso.isEmpty(), "progreso a 0 en el ciclo nuevo");
    }

    /** D12: la sesion abierta del ultimo habito desbloquea en el instante calculado; al cerrarse no duplica nada. */
    public static void pruebaSesionAbiertaDesbloquea() {
        MotorCiclos m = tiktokBloqueado();
        m.aplicarCerrado(LECTURA, iv(B, B + 30 * MIN), r(B + 30 * MIN));
        m.tomarTransiciones();
        m.aplicarAbierto(MEDITACION, T0 + B + 40 * MIN, T0 + B + 50 * MIN, r(B + 50 * MIN));
        Ciclo t = c(m, TIKTOK);
        igual(Estado.BLOQUEADO, t.estado);
        igual(0L, t.progreso(MEDITACION));   // abierta: no confirma
        igual(0, m.tomarTransiciones().size());
        m.aplicarAbierto(MEDITACION, T0 + B + 40 * MIN, T0 + B + 56 * MIN, r(B + 56 * MIN));
        List<Transicion> tr = m.tomarTransiciones();
        igual(T0 + B + 55 * MIN, unica(tr, Tipo.DESBLOQUEO).wall);
        igual(1, cuantas(tr, Tipo.REGLA_CUMPLIDA));
        igual(Estado.DISPONIBLE, t.estado);
        // Al cerrarse la sesion, ya no hay bloqueo: no suma a nada ni repite transiciones
        m.aplicarCerrado(MEDITACION, iv(40 * MIN + B, 70 * MIN + B), r(B + 70 * MIN));
        igual(0, m.tomarTransiciones().size());
        cierto(t.progreso.isEmpty(), "sin progreso en el ciclo nuevo");
    }

    /** Una regla cumplida con la sesion abierta se anuncia una sola vez, aunque luego se cierre. */
    public static void pruebaReglaCumplidaUnaVez() {
        MotorCiclos m = tiktokBloqueado();
        m.aplicarAbierto(LECTURA, T0 + B, T0 + B + 31 * MIN, r(B + 31 * MIN));
        igual(1, cuantas(m.tomarTransiciones(), Tipo.REGLA_CUMPLIDA));
        m.aplicarAbierto(LECTURA, T0 + B, T0 + B + 32 * MIN, r(B + 32 * MIN));
        m.aplicarCerrado(LECTURA, iv(B, B + 33 * MIN), r(B + 33 * MIN));
        igual(0, m.tomarTransiciones().size());
        igual(30 * MIN, c(m, TIKTOK).progreso(LECTURA));   // tope en el objetivo
    }

    /** D18: tras desbloquear por habitos, el uso de la restringida cuenta en el ciclo nuevo (mismo lote, en orden). */
    public static void pruebaUsoTrasDesbloqueoPorHabitos() {
        MotorCiclos m = tiktokBloqueado();
        m.aplicarCerrado(LECTURA, iv(B, B + 30 * MIN), r(B + 90 * MIN));
        m.aplicarCerrado(MEDITACION, iv(B + 30 * MIN, B + 45 * MIN), r(B + 90 * MIN));
        m.aplicarCerrado(TIKTOK, iv(B + 50 * MIN, B + 60 * MIN), r(B + 90 * MIN));
        Ciclo t = c(m, TIKTOK);
        igual(Estado.DISPONIBLE, t.estado);
        igual(T0 + B + 45 * MIN, t.inicio);
        igual(10 * MIN, t.consumo);
    }

    /** D17: proceso muerto con el habito abierto; al volver, mismo progreso e instante de desbloqueo. */
    public static void pruebaProcesoMuertoMismoResultado() {
        MotorCiclos vivo = tiktokBloqueado(), muerto = tiktokBloqueado();
        vivo.aplicarCerrado(LECTURA, iv(B + 5 * MIN, B + 35 * MIN), r(B + 35 * MIN));
        for (long t = B + 50 * MIN; t <= B + 70 * MIN; t += MIN)
            vivo.aplicarAbierto(MEDITACION, T0 + B + 50 * MIN, T0 + t, r(t));
        // El muerto ve todo de golpe 30 min despues
        muerto.aplicarCerrado(LECTURA, iv(B + 5 * MIN, B + 35 * MIN), r(B + 100 * MIN));
        muerto.aplicarCerrado(MEDITACION, iv(B + 50 * MIN, B + 80 * MIN), r(B + 100 * MIN));
        Transicion a = unica(vivo.tomarTransiciones(), Tipo.DESBLOQUEO), b = unica(muerto.tomarTransiciones(), Tipo.DESBLOQUEO);
        igual(T0 + B + 65 * MIN, a.wall);
        igual(a.wall, b.wall);
        igual(c(vivo, TIKTOK).inicio, c(muerto, TIKTOK).inicio);
    }

    /** Sin reglas solo desbloquea la espera; una app no restringida no se ve afectada por los habitos. */
    public static void pruebaSinReglasSoloEspera() {
        Map<String, ConfigRestringida> cfg = configReferencia();
        cfg.put(TIKTOK, cfg.get(TIKTOK).conReglas(null));
        MotorCiclos m = motor(cfg);
        m.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        m.aplicarCerrado(LECTURA, iv(30 * MIN, 3 * H), r(3 * H));
        igual(Estado.BLOQUEADO, c(m, TIKTOK).estado);
        igual(Estado.DISPONIBLE, c(m, INSTAGRAM).estado);   // no bloqueada: Lectura no le afecta
        cierto(c(m, INSTAGRAM).progreso.isEmpty(), "sin progreso fuera del bloqueo");
    }

    /** Los cambios de reglas durante el bloqueo no afectan al ciclo en curso (D4): vale la copia congelada. */
    public static void pruebaReglasCongeladas() {
        Map<String, ConfigRestringida> cfg = configReferencia();
        MotorCiclos m = motor(cfg);
        m.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        Map<String, ConfigRestringida> nueva = configReferencia();
        nueva.put(TIKTOK, nueva.get(TIKTOK).conReglas(reglas(LECTURA, 60 * MIN, MEDITACION, 15 * MIN)));
        MotorCiclos m2 = new MotorCiclos(m.ciclos().values(), nueva);
        m2.aplicarCerrado(LECTURA, iv(B, B + 30 * MIN), r(B + 30 * MIN));
        m2.aplicarCerrado(MEDITACION, iv(B + 30 * MIN, B + 45 * MIN), r(B + 45 * MIN));
        igual(Estado.DISPONIBLE, c(m2, TIKTOK).estado);   // con la congelada (30 min) ya basta
        igual(60 * MIN, c(m2, TIKTOK).config.reglas.get(LECTURA));   // el ciclo nuevo congela la nueva
    }

    /** D16: aviso si los objetivos suman tanto como la espera. */
    public static void pruebaAvisoReglas() {
        ConfigRestringida t = configReferencia().get(TIKTOK);
        igual(null, Configuracion.avisoReglas(t));
        cierto(Configuracion.avisoReglas(t.conReglas(reglas(LECTURA, 3 * H, MEDITACION, H))) != null, "4 h de objetivos con 4 h de espera");
        igual(null, Configuracion.avisoReglas(t.conReglas(null)));
    }

    /** Progreso y reglas anunciadas se guardan y se recuperan como texto. */
    public static void pruebaProgresoTexto() {
        MotorCiclos m = tiktokBloqueado();
        m.aplicarCerrado(LECTURA, iv(B, B + 30 * MIN), r(B + 30 * MIN));
        m.aplicarCerrado(MEDITACION, iv(B + 31 * MIN, B + 36 * MIN), r(B + 36 * MIN));
        Ciclo t = c(m, TIKTOK);
        Ciclo copia = new Ciclo(TIKTOK, t.numero, t.inicio, t.config);
        copia.progresoDe(t.progresoTexto());
        copia.cumplidasDe(t.cumplidasTexto());
        igual(t.progreso, copia.progreso);
        igual(t.cumplidas, copia.cumplidas);
        igual(5 * MIN, copia.progreso(MEDITACION));
    }

    /** Habitos de los ciclos: todos (para contarlos) o solo los de bloqueados (cadencia y latido). */
    public static void pruebaHabitosDeLosCiclos() {
        MotorCiclos m = motor();
        igual(0, m.habitos(true).size());
        igual(3, m.habitos(false).size());
        m.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        cierto(m.habitos(true).contains(MEDITACION) && !m.habitos(true).contains(EJERCICIO), "" + m.habitos(true));
    }
}
