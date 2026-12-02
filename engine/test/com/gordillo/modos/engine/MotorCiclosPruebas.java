package com.gordillo.modos.engine;

import static com.gordillo.modos.engine.Ejecutor.cierto;
import static com.gordillo.modos.engine.Ejecutor.igual;

import com.gordillo.modos.engine.Ciclo.Estado;
import com.gordillo.modos.engine.Transicion.Tipo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Ejemplos de BUSINESS_RULES §7 que tocan a la fase 3 (1, 2, 6, 7 y 8) y casos de reloj, avisos y configuracion. */
public final class MotorCiclosPruebas {
    static final String TIKTOK = "tiktok", INSTAGRAM = "instagram", LECTURA = "lectura", MEDITACION = "meditacion",
            EJERCICIO = "ejercicio";
    static final long MIN = 60000, H = 3600000;
    /** Instante 0 de las pruebas (wall); la tablet arranco una hora antes. */
    static final long T0 = 1_800_000_000_000L, ARRANQUE = T0 - H;

    static Reloj r(long t) { return new Reloj(T0 + t, T0 + t - ARRANQUE, 1); }

    static Intervalo iv(long a, long b) { return new Intervalo(T0 + a, T0 + b); }

    static Map<String, Long> reglas(Object... kv) {
        Map<String, Long> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Long) kv[i + 1]);
        return m;
    }

    static Map<String, ConfigRestringida> configReferencia() {
        Map<String, ConfigRestringida> m = new LinkedHashMap<>();
        m.put(TIKTOK, new ConfigRestringida(TIKTOK, 25 * MIN, 4 * H, reglas(LECTURA, 30 * MIN, MEDITACION, 15 * MIN)));
        m.put(INSTAGRAM, new ConfigRestringida(INSTAGRAM, 40 * MIN, 3 * H, reglas(LECTURA, 20 * MIN, EJERCICIO, 25 * MIN)));
        return m;
    }

    static Set<String> habitos() { return new HashSet<>(java.util.Arrays.asList(LECTURA, MEDITACION, EJERCICIO)); }

    /** Motor con las dos apps dadas de alta en T0. */
    static MotorCiclos motor() { return motor(configReferencia()); }

    static MotorCiclos motor(Map<String, ConfigRestringida> cfg) {
        MotorCiclos m = new MotorCiclos(null, cfg);
        Map<String, Long> altas = new HashMap<>();
        for (String p : cfg.keySet()) altas.put(p, T0);
        m.sincronizar(altas, r(0));
        m.tomarTransiciones();
        return m;
    }

    static Ciclo c(MotorCiclos m, String p) { return m.ciclos().get(p); }

    static Transicion unica(List<Transicion> l, Tipo t) {
        Transicion r = null;
        for (Transicion x : l) if (x.tipo == t) { cierto(r == null, "mas de una " + t + ": " + l); r = x; }
        cierto(r != null, "no hubo " + t + ": " + l);
        return r;
    }

    static int cuantas(List<Transicion> l, Tipo t) {
        int n = 0;
        for (Transicion x : l) if (x.tipo == t) n++;
        return n;
    }

    // ---------- ejemplos de referencia ----------

    /** 1. TikTok 10 + 15 min en dos sesiones: bloqueo exacto al minuto 25 de uso; Instagram sigue DISPONIBLE. */
    public static void pruebaEjemplo1() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 10 * MIN), r(10 * MIN));
        igual(Estado.DISPONIBLE, c(m, TIKTOK).estado);
        igual(10 * MIN, c(m, TIKTOK).consumo);
        m.aplicarCerrado(TIKTOK, iv(60 * MIN, 75 * MIN), r(75 * MIN));
        igual(Estado.BLOQUEADO, c(m, TIKTOK).estado);
        igual(T0 + 75 * MIN, c(m, TIKTOK).bloqueadoEn);
        igual(25 * MIN, c(m, TIKTOK).consumo);
        igual(T0 + 75 * MIN, unica(m.tomarTransiciones(), Tipo.BLOQUEO).wall);
        igual(Estado.DISPONIBLE, c(m, INSTAGRAM).estado);
        igual(0L, c(m, INSTAGRAM).consumo);
    }

    /** 2. Sin habitos, se desbloquea exactamente a las 4 h del bloqueo, con consumo 0. */
    public static void pruebaEjemplo2() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        long b = 25 * MIN;
        m.avanzar(r(b + 4 * H - 1));
        igual(Estado.BLOQUEADO, c(m, TIKTOK).estado);
        igual(1L, c(m, TIKTOK).esperaRestante(r(b + 4 * H - 1)));
        m.tomarTransiciones();
        m.avanzar(r(b + 4 * H + 3000));   // detectado 3 s tarde: el desbloqueo es el instante calculado
        Ciclo t = c(m, TIKTOK);
        igual(Estado.DISPONIBLE, t.estado);
        igual(2, t.numero);
        igual(0L, t.consumo);
        igual(T0 + b + 4 * H, t.inicio);
        igual(T0 + b + 4 * H, unica(m.tomarTransiciones(), Tipo.DESBLOQUEO).wall);
    }

    /** 6. Sesion que cruza el limite: solo cuenta hasta el limite; el resto no pasa al ciclo siguiente. */
    public static void pruebaEjemplo6() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 40 * MIN), r(40 * MIN));
        Ciclo t = c(m, TIKTOK);
        igual(T0 + 25 * MIN, t.bloqueadoEn);
        igual(25 * MIN, t.consumo);
        m.avanzar(r(25 * MIN + 4 * H));
        igual(Estado.DISPONIBLE, t.estado);
        igual(0L, t.consumo);   // los 15 min de exceso no se arrastran
    }

    /** 7. Bajar el objetivo de Lectura durante el bloqueo: rechazado. Fuera del bloqueo, aceptado (siguiente ciclo). */
    public static void pruebaEjemplo7() {
        Map<String, ConfigRestringida> cfg = configReferencia();
        MotorCiclos m = motor(cfg);
        ConfigRestringida bajar = cfg.get(TIKTOK).conReglas(reglas(LECTURA, 20 * MIN, MEDITACION, 15 * MIN));
        igual(null, Configuracion.validarRestringida(bajar, cfg, habitos(), m.ciclos()));   // aun DISPONIBLE

        m.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        cierto(Configuracion.validarRestringida(bajar, cfg, habitos(), m.ciclos()) != null, "bajar un objetivo en bloqueo se rechaza");
        ConfigRestringida quitar = cfg.get(TIKTOK).conReglas(reglas(LECTURA, 30 * MIN));
        cierto(Configuracion.validarRestringida(quitar, cfg, habitos(), m.ciclos()) != null, "quitar una regla en bloqueo se rechaza");
        cierto(Configuracion.validarQuitarRestringida(TIKTOK, m.ciclos()) != null, "quitar la app en bloqueo se rechaza");
        cierto(Configuracion.validarQuitarHabito(MEDITACION, cfg, m.ciclos()) != null, "quitar un habito en uso en bloqueo se rechaza");
        ConfigRestringida subir = cfg.get(TIKTOK).conReglas(reglas(LECTURA, 40 * MIN, MEDITACION, 15 * MIN));
        igual(null, Configuracion.validarRestringida(subir, cfg, habitos(), m.ciclos()));
        // Instagram no esta bloqueada: sus cambios se aceptan
        igual(null, Configuracion.validarQuitarRestringida(INSTAGRAM, m.ciclos()));
    }

    /** 8. Proceso muerto 10 min con TikTok abierto: mismo consumo e instante de bloqueo que sin interrupcion. */
    public static void pruebaEjemplo8() {
        MotorCiclos vivo = motor(), muerto = motor();
        for (long t = 5000; t <= 40 * MIN; t += 5000) {
            vivo.aplicarAbierto(TIKTOK, T0, T0 + t, r(t));
            vivo.avanzar(r(t));
            boolean caido = t > 20 * MIN && t < 30 * MIN;   // sin consultas mientras el proceso esta muerto
            if (!caido) { muerto.aplicarAbierto(TIKTOK, T0, T0 + t, r(t)); muerto.avanzar(r(t)); }
        }
        igual(T0 + 25 * MIN, c(vivo, TIKTOK).bloqueadoEn);
        igual(c(vivo, TIKTOK).bloqueadoEn, c(muerto, TIKTOK).bloqueadoEn);
        igual(c(vivo, TIKTOK).consumo, c(muerto, TIKTOK).consumo);
        igual(c(vivo, TIKTOK).esperaTranscurrida(r(40 * MIN)), c(muerto, TIKTOK).esperaTranscurrida(r(40 * MIN)));
        igual(15 * MIN, c(muerto, TIKTOK).esperaTranscurrida(r(40 * MIN)));
        // La sesion se cierra al final: no se cuenta dos veces
        muerto.aplicarCerrado(TIKTOK, iv(0, 41 * MIN), r(41 * MIN));
        igual(25 * MIN, c(muerto, TIKTOK).consumo);
        igual(1, cuantas(muerto.tomarTransiciones(), Tipo.BLOQUEO));
    }

    // ---------- sesion abierta, avisos ----------

    public static void pruebaSesionAbiertaNoConfirmaConsumo() {
        MotorCiclos m = motor();
        m.aplicarAbierto(TIKTOK, T0, T0 + 10 * MIN, r(10 * MIN));
        igual(0L, c(m, TIKTOK).consumo);
        igual(15 * MIN, MotorCiclos.restante(c(m, TIKTOK), T0, T0 + 10 * MIN));
        m.aplicarCerrado(TIKTOK, iv(0, 12 * MIN), r(12 * MIN));
        igual(12 * MIN, c(m, TIKTOK).consumo);
    }

    /** D11: aviso al quedar 2 min, una sola vez por ciclo, en el instante en que se cruzo el umbral. */
    public static void pruebaAvisoDosMinutos() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 20 * MIN), r(20 * MIN));
        m.aplicarAbierto(TIKTOK, T0 + 30 * MIN, T0 + 32 * MIN, r(32 * MIN));
        igual(0, m.tomarTransiciones().size());
        m.aplicarAbierto(TIKTOK, T0 + 30 * MIN, T0 + 34 * MIN, r(34 * MIN));
        igual(T0 + 33 * MIN, unica(m.tomarTransiciones(), Tipo.AVISO).wall);
        m.aplicarAbierto(TIKTOK, T0 + 30 * MIN, T0 + 34 * MIN + 5000, r(34 * MIN + 5000));
        igual(0, m.tomarTransiciones().size());
        m.aplicarAbierto(TIKTOK, T0 + 30 * MIN, T0 + 36 * MIN, r(36 * MIN));
        List<Transicion> l = m.tomarTransiciones();
        igual(T0 + 35 * MIN, unica(l, Tipo.BLOQUEO).wall);
        igual(0, cuantas(l, Tipo.AVISO));
    }

    public static void pruebaSinAvisoSiSeCruzaDeGolpe() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 30 * MIN), r(30 * MIN));
        List<Transicion> l = m.tomarTransiciones();
        igual(0, cuantas(l, Tipo.AVISO));
        igual(1, cuantas(l, Tipo.BLOQUEO));
    }

    public static void pruebaAvisoConLimiteCorto() {
        // Modo de pruebas: limite 1 min -> aviso a los 30 s
        Map<String, ConfigRestringida> cfg = new LinkedHashMap<>();
        cfg.put(TIKTOK, new ConfigRestringida(TIKTOK, MIN, 3 * MIN, null));
        MotorCiclos m = motor(cfg);
        m.aplicarAbierto(TIKTOK, T0, T0 + 40000, r(40000));
        igual(T0 + 30000, unica(m.tomarTransiciones(), Tipo.AVISO).wall);
    }

    // ---------- reloj de la espera ----------

    /** Un salto del reloj de pared dentro del mismo arranque no adelanta la espera. */
    public static void pruebaSaltoDeHoraNoAdelantaLaEspera() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        // 10 min reales despues, la hora de pared se adelanta 5 h
        Reloj salto = new Reloj(T0 + 25 * MIN + 10 * MIN + 5 * H, T0 + 35 * MIN - ARRANQUE, 1);
        m.avanzar(salto);
        igual(Estado.BLOQUEADO, c(m, TIKTOK).estado);
        igual(10 * MIN, c(m, TIKTOK).esperaTranscurrida(salto));
    }

    /** D3: la espera avanza con la tablet apagada; tras reiniciar se suma lo corrido y lo apagado. */
    public static void pruebaReinicioDuranteLaEspera() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        Reloj ultimo = r(25 * MIN + H);                 // ultima lectura guardada antes de apagar
        long arranque2 = T0 + 25 * MIN + H + 30 * MIN;  // 30 min apagada
        Reloj tras = new Reloj(arranque2 + 2 * MIN, 2 * MIN, 2);
        m.cambioDeArranque(ultimo, tras);
        igual(H + 30 * MIN + 2 * MIN, c(m, TIKTOK).esperaTranscurrida(tras));
        // desbloqueo exacto a las 4 h del bloqueo
        long fin = T0 + 25 * MIN + 4 * H;
        m.avanzar(new Reloj(fin - 1, fin - 1 - arranque2, 2));
        igual(Estado.BLOQUEADO, c(m, TIKTOK).estado);
        m.avanzar(new Reloj(fin + 5000, fin + 5000 - arranque2, 2));
        igual(Estado.DISPONIBLE, c(m, TIKTOK).estado);
        igual(fin, c(m, TIKTOK).inicio);
    }

    /** Dos reinicios seguidos y sin lectura del arranque intermedio: se usa el ancla. */
    public static void pruebaReinicioSinUltimaLectura() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        long arranque3 = T0 + 25 * MIN + 2 * H;
        Reloj tras = new Reloj(arranque3 + MIN, MIN, 3);
        m.cambioDeArranque(null, tras);
        igual(2 * H + MIN, c(m, TIKTOK).esperaTranscurrida(tras));
    }

    /** Limite cruzado en un arranque anterior (sesion cerrada por latido al volver): la espera cuenta desde ese instante. */
    public static void pruebaBloqueoDeUnArranqueAnterior() {
        MotorCiclos m = motor();
        long arranque2 = T0 + 2 * H;
        Reloj tras = new Reloj(arranque2 + MIN, MIN, 2);
        m.aplicarCerrado(TIKTOK, iv(0, 30 * MIN), tras);
        Ciclo t = c(m, TIKTOK);
        igual(T0 + 25 * MIN, t.bloqueadoEn);
        igual(2 * H - 25 * MIN + MIN, t.esperaTranscurrida(tras));
    }

    // ---------- configuracion y ciclos ----------

    /** D4: un cambio de configuracion se aplica en el ciclo siguiente, no en el actual. */
    public static void pruebaCambioAlSiguienteCiclo() {
        Map<String, ConfigRestringida> cfg = configReferencia();
        MotorCiclos m = motor(cfg);
        m.aplicarCerrado(TIKTOK, iv(0, 20 * MIN), r(20 * MIN));
        Map<String, ConfigRestringida> nueva = new LinkedHashMap<>(cfg);
        nueva.put(TIKTOK, new ConfigRestringida(TIKTOK, 10 * MIN, 1 * H, cfg.get(TIKTOK).reglas));
        // el contador crea el motor en cada consulta con lo guardado y la configuracion deseada del momento
        List<Ciclo> guardados = new ArrayList<>(m.ciclos().values());
        MotorCiclos m2 = new MotorCiclos(guardados, nueva);
        m2.aplicarCerrado(TIKTOK, iv(30 * MIN, 34 * MIN), r(34 * MIN));
        igual(Estado.DISPONIBLE, c(m2, TIKTOK).estado);   // sigue con el limite congelado de 25 min
        m2.aplicarCerrado(TIKTOK, iv(40 * MIN, 41 * MIN), r(41 * MIN));
        igual(T0 + 41 * MIN, c(m2, TIKTOK).bloqueadoEn);
        igual(4 * H, c(m2, TIKTOK).config.esperaMs);       // espera congelada del ciclo bloqueado
        m2.avanzar(r(41 * MIN + 4 * H));
        igual(10 * MIN, c(m2, TIKTOK).config.limiteMs);    // ciclo nuevo con la configuracion nueva
        igual(1 * H, c(m2, TIKTOK).config.esperaMs);
    }

    /** D5: una app nueva empieza su ciclo en el alta; el uso anterior no cuenta. */
    public static void pruebaAltaNoCuentaUsoAnterior() {
        Map<String, ConfigRestringida> cfg = new LinkedHashMap<>();
        cfg.put(TIKTOK, configReferencia().get(TIKTOK));
        MotorCiclos m = new MotorCiclos(null, cfg);
        m.sincronizar(Collections.singletonMap(TIKTOK, T0 + 10 * MIN), r(10 * MIN));
        igual(Tipo.ALTA, unica(m.tomarTransiciones(), Tipo.ALTA).tipo);
        m.aplicarCerrado(TIKTOK, iv(0, 15 * MIN), r(15 * MIN));
        igual(5 * MIN, c(m, TIKTOK).consumo);
    }

    public static void pruebaBajaRetiraElCiclo() {
        MotorCiclos m = new MotorCiclos(motor().ciclos().values(), Collections.singletonMap(INSTAGRAM, configReferencia().get(INSTAGRAM)));
        m.sincronizar(Collections.<String, Long>emptyMap(), r(MIN));
        igual(null, c(m, TIKTOK));
        igual(TIKTOK, unica(m.tomarTransiciones(), Tipo.BAJA).paquete);
        cierto(c(m, INSTAGRAM) != null, "la otra app sigue");
    }

    public static void pruebaRestringidaYHabitoSonExclusivos() {
        Map<String, ConfigRestringida> cfg = configReferencia();
        cierto(Configuracion.validarHabito(TIKTOK, cfg) != null, "una restringida no puede ser habito");
        igual(null, Configuracion.validarHabito("otra.app", cfg));
        ConfigRestringida lecturaRestringida = new ConfigRestringida(LECTURA, MIN, MIN, null);
        cierto(Configuracion.validarRestringida(lecturaRestringida, cfg, habitos(), new HashMap<String, Ciclo>()) != null,
                "un habito no puede ser restringida");
        ConfigRestringida reglaDesconocida = cfg.get(TIKTOK).conReglas(reglas("no.es.habito", MIN));
        cierto(Configuracion.validarRestringida(reglaDesconocida, cfg, habitos(), new HashMap<String, Ciclo>()) != null,
                "una regla debe usar un habito del catalogo");
    }

    /** Sin bloqueo real se puede seguir usando la app: lo de despues del desbloqueo cuenta en el ciclo nuevo. */
    public static void pruebaUsoQueSigueTrasElDesbloqueo() {
        Map<String, ConfigRestringida> cfg = new LinkedHashMap<>();
        cfg.put(TIKTOK, new ConfigRestringida(TIKTOK, MIN, 3 * MIN, null));
        MotorCiclos m = motor(cfg);
        // una sola sesion de 6 min: 1 min de uso, 3 de espera, y 2 min en el ciclo nuevo
        m.aplicarCerrado(TIKTOK, iv(0, 6 * MIN), r(6 * MIN));
        Ciclo t = c(m, TIKTOK);
        igual(2, t.numero);
        igual(T0 + 4 * MIN, t.inicio);
        igual(Estado.BLOQUEADO, t.estado);   // los 2 min del ciclo nuevo superan el limite de 1 min
        igual(T0 + 5 * MIN, t.bloqueadoEn);
        List<Transicion> l = m.tomarTransiciones();
        igual(2, cuantas(l, Tipo.BLOQUEO));
        igual(1, cuantas(l, Tipo.DESBLOQUEO));
    }

    public static void pruebaGuardarYCargarCiclo() {
        MotorCiclos m = motor();
        m.aplicarCerrado(TIKTOK, iv(0, 25 * MIN), r(25 * MIN));
        Ciclo a = c(m, TIKTOK);
        Ciclo b = new Ciclo(a.paquete, a.numero, a.inicio,
                new ConfigRestringida(a.config.paquete, a.config.limiteMs, a.config.esperaMs, ConfigRestringida.reglasDe(a.config.reglasTexto())));
        b.estado = a.estado; b.consumo = a.consumo; b.avisado = a.avisado; b.bloqueadoEn = a.bloqueadoEn;
        b.ancla = new Reloj(a.ancla.wall, a.ancla.elapsed, a.ancla.boot); b.esperaBase = a.esperaBase;
        igual(a.config, b.config);
        igual(a.esperaTranscurrida(r(H)), b.esperaTranscurrida(r(H)));
    }
}
