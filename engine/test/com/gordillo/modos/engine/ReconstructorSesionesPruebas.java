package com.gordillo.modos.engine;

import static com.gordillo.modos.engine.Datos.TIKTOK;
import static com.gordillo.modos.engine.Datos.ev;
import static com.gordillo.modos.engine.Ejecutor.cierto;
import static com.gordillo.modos.engine.Ejecutor.igual;
import static com.gordillo.modos.engine.EventoUso.Tipo.*;
import static com.gordillo.modos.engine.ReconstructorSesiones.SIN_PAUSA;

import com.gordillo.modos.engine.ReconstructorSesiones.Cierre;
import com.gordillo.modos.engine.ReconstructorSesiones.SesionAbierta;
import com.gordillo.modos.engine.ReconstructorSesiones.SesionCerrada;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class ReconstructorSesionesPruebas {
    private static final String P = "app.prueba", OTRA = "app.otra", A = "A", B = "B";

    private static Map<String, Long> obs(String... paquetes) {
        Map<String, Long> m = new HashMap<>();
        for (String p : paquetes) m.put(p, 0L);
        return m;
    }

    private static List<SesionCerrada> correr(Map<String, Long> observadas, long latido, long ahora, EventoUso... eventos) {
        ReconstructorSesiones r = new ReconstructorSesiones(observadas, latido, null);
        Lote.aplicar(new Cursor(0, null), r, Arrays.asList(eventos), ahora);
        return r.tomarCerradas();
    }

    private static SesionCerrada s(String p, long a, long b, Cierre c) { return new SesionCerrada(p, new Intervalo(a, b), c); }

    // ---------- reglas basicas ----------

    public static void pruebaResumedPaused() {
        igual(Collections.singletonList(s(P, 1000, 61000, Cierre.PAUSA)),
                correr(obs(P), SIN_PAUSA, 70000, ev(1000, RESUMED, P, A), ev(61000, PAUSED, P, A)));
    }

    public static void pruebaHuecoMenorDeUnSegundoNoCorta() {
        // E4: PAUSED(A) -> RESUMED(B) del mismo paquete con 14 ms de hueco
        igual(Collections.singletonList(s(P, 0, 50000, Cierre.PAUSA)),
                correr(obs(P), SIN_PAUSA, 60000, ev(0, RESUMED, P, A), ev(20000, PAUSED, P, A), ev(20014, RESUMED, P, B),
                        ev(20500, STOPPED, P, A), ev(50000, PAUSED, P, B)));
    }

    public static void pruebaHuecoDeUnSegundoCorta() {
        igual(Arrays.asList(s(P, 0, 20000, Cierre.PAUSA), s(P, 21000, 30000, Cierre.PAUSA)),
                correr(obs(P), SIN_PAUSA, 40000, ev(0, RESUMED, P, A), ev(20000, PAUSED, P, A), ev(21000, RESUMED, P, A),
                        ev(30000, PAUSED, P, A)));
    }

    public static void pruebaPausaPendienteNoSeCierraAntesDeTiempo() {
        ReconstructorSesiones r = new ReconstructorSesiones(obs(P), SIN_PAUSA, null);
        Cursor c = new Cursor(0, null);
        Lote.aplicar(c, r, Arrays.asList(ev(0, RESUMED, P, A), ev(10000, PAUSED, P, A)), 10500);
        igual(0, r.tomarCerradas().size());
        igual(10000L, r.abiertas().get(0).pausa);
        cierto(!r.hayObservadaEnPrimerPlano(), "con la pausa pendiente no hace falta latido");
        Lote.aplicar(c, r, Collections.<EventoUso>emptyList(), 11000);
        igual(Collections.singletonList(s(P, 0, 10000, Cierre.PAUSA)), r.tomarCerradas());
        igual(0, r.abiertas().size());
    }

    public static void pruebaPantallaApagadaCierraTodo() {
        // E3: SCREEN_NON_INTERACTIVE llega 0,3 s antes que el PAUSED; el PAUSED posterior se ignora
        igual(Collections.singletonList(s(P, 0, 30000, Cierre.PANTALLA)),
                correr(obs(P), SIN_PAUSA, 40000, ev(0, RESUMED, P, A), ev(30000, PANTALLA_APAGADA, "android", ""),
                        ev(30300, PAUSED, P, A), ev(30500, STOPPED, P, A)));
    }

    public static void pruebaApagadoCierraTodo() {
        igual(Collections.singletonList(s(P, 0, 30000, Cierre.APAGADO)),
                correr(obs(P), SIN_PAUSA, 40000, ev(0, RESUMED, P, A), ev(30000, APAGADO, "android", "")));
    }

    public static void pruebaArranqueCierraEnElUltimoLatido() {
        igual(Collections.singletonList(s(P, 0, 45000, Cierre.LATIDO)),
                correr(obs(P), 45000, 200000, ev(0, RESUMED, P, A), ev(100000, ARRANQUE, "android", "")));
    }

    public static void pruebaArranqueSinLatidoNoSuma() {
        // Sin latido posterior al inicio no se sabe cuanto duro: nunca contar de mas
        igual(0, correr(obs(P), SIN_PAUSA, 200000, ev(0, RESUMED, P, A), ev(100000, ARRANQUE, "android", "")).size());
        igual(0, correr(obs(P), 5, 200000, ev(10, RESUMED, P, A), ev(100000, ARRANQUE, "android", "")).size());
    }

    public static void pruebaArranqueNuncaCierraDespuesDelArranque() {
        igual(Collections.singletonList(s(P, 0, 100000, Cierre.LATIDO)),
                correr(obs(P), 150000, 200000, ev(0, RESUMED, P, A), ev(100000, ARRANQUE, "android", "")));
    }

    public static void pruebaArranqueRespetaLaPausaPendiente() {
        igual(Collections.singletonList(s(P, 0, 10000, Cierre.PAUSA)),
                correr(obs(P), 9000, 200000, ev(0, RESUMED, P, A), ev(10000, PAUSED, P, A), ev(10500, ARRANQUE, "android", "")));
    }

    public static void pruebaRespaldoDeReinicioSinEventoDeArranque() {
        ReconstructorSesiones r = new ReconstructorSesiones(obs(P), 30000, null);
        Lote.aplicar(new Cursor(0, null), r, Collections.singletonList(ev(0, RESUMED, P, A)), 40000);
        r.cerrarAnterioresA(90000);
        igual(Collections.singletonList(s(P, 0, 30000, Cierre.LATIDO)), r.tomarCerradas());
        // Una sesion que empieza despues del arranque no se toca
        Lote.aplicar(new Cursor(0, null), r, Collections.singletonList(ev(95000, RESUMED, P, A)), 96000);
        r.cerrarAnterioresA(90000);
        igual(0, r.tomarCerradas().size());
        igual(1, r.abiertas().size());
    }

    public static void pruebaSoloEmiteObservadas() {
        igual(Collections.singletonList(s(P, 0, 10000, Cierre.PAUSA)),
                correr(obs(P), SIN_PAUSA, 60000, ev(0, RESUMED, P, A), ev(10000, PAUSED, P, A),
                        ev(10010, RESUMED, OTRA, A), ev(50000, PAUSED, OTRA, A)));
    }

    public static void pruebaRecorteAlAlta() {
        // D5: el uso anterior al alta no cuenta; una sesion ya abierta cuenta desde el alta
        Map<String, Long> m = new HashMap<>();
        m.put(P, 20000L);
        igual(Collections.singletonList(s(P, 20000, 30000, Cierre.PAUSA)),
                correr(m, SIN_PAUSA, 60000, ev(0, RESUMED, P, A), ev(30000, PAUSED, P, A)));
        igual(0, correr(m, SIN_PAUSA, 60000, ev(0, RESUMED, P, A), ev(10000, PAUSED, P, A)).size());
    }

    public static void pruebaStoppedComoRespaldoDelPaused() {
        igual(Collections.singletonList(s(P, 0, 30500, Cierre.PAUSA)),
                correr(obs(P), SIN_PAUSA, 60000, ev(0, RESUMED, P, A), ev(30500, STOPPED, P, A)));
    }

    public static void pruebaDosActividadesAbiertas() {
        // Mientras quede una actividad en RESUMED el paquete sigue en primer plano
        igual(Collections.singletonList(s(P, 0, 40000, Cierre.PAUSA)),
                correr(obs(P), SIN_PAUSA, 60000, ev(0, RESUMED, P, A), ev(5000, RESUMED, P, B),
                        ev(20000, PAUSED, P, A), ev(40000, PAUSED, P, B)));
    }

    public static void pruebaEstadoGuardadoYCargado() {
        ReconstructorSesiones r = new ReconstructorSesiones(obs(P), SIN_PAUSA, null);
        Cursor c = new Cursor(0, null);
        Lote.aplicar(c, r, Arrays.asList(ev(0, RESUMED, P, A), ev(100, RESUMED, P, B)), 5000);
        List<SesionAbierta> guardadas = new ArrayList<>();
        for (SesionAbierta a : r.abiertas())
            guardadas.add(new SesionAbierta(a.paquete, a.inicio, SesionAbierta.actividadesDe(a.actividadesTexto()), a.pausa));
        ReconstructorSesiones r2 = new ReconstructorSesiones(obs(P), SIN_PAUSA, guardadas);
        Cursor c2 = Cursor.desde(c.ts(), c.bordeTexto());
        Lote.aplicar(c2, r2, Arrays.asList(ev(100, RESUMED, P, B), ev(7000, PAUSED, P, A), ev(9000, PAUSED, P, B)), 12000);
        igual(Collections.singletonList(s(P, 0, 9000, Cierre.PAUSA)), r2.tomarCerradas());
    }

    // ---------- secuencias reales de la fase 0 ----------

    private static List<SesionCerrada> tiktok(long latido) {
        List<EventoUso> ev = Datos.sonda();
        Map<String, Long> m = new HashMap<>();
        m.put(TIKTOK, 0L);
        ReconstructorSesiones r = new ReconstructorSesiones(m, latido, null);
        Lote.aplicar(new Cursor(0, null), r, ev, ev.get(ev.size() - 1).ts + 60000);
        return r.tomarCerradas();
    }

    private static SesionCerrada buscar(List<SesionCerrada> l, long inicio) {
        for (SesionCerrada s : l) if (s.intervalo.inicio == inicio) return s;
        throw new AssertionError("no hay sesion que empiece en " + inicio + ": " + l);
    }

    private static void dura(List<SesionCerrada> l, long inicio, long ms) { igual(ms, buscar(l, inicio).intervalo.duracion()); }

    public static void pruebaFase0E1() { dura(tiktok(SIN_PAUSA), 1796236840258L, 122615); }       // 120 s por ADB -> 122,6 s

    public static void pruebaFase0E2() {
        List<SesionCerrada> l = tiktok(SIN_PAUSA);
        dura(l, 1796236973441L, 61594);
        dura(l, 1796237065461L, 61411);   // la pausa de 30 s no cuenta
    }

    public static void pruebaFase0E3() {
        List<SesionCerrada> l = tiktok(SIN_PAUSA);
        SesionCerrada antes = buscar(l, 1796237136517L);
        igual(Cierre.PANTALLA, antes.cierre);
        igual(31687L, antes.intervalo.duracion());   // hasta SCREEN_NON_INTERACTIVE, no hasta el PAUSED 0,3 s despues
        dura(l, 1796237237360L, 45547);              // vuelve a contar al desbloquear
    }

    public static void pruebaFase0E4() { dura(tiktok(SIN_PAUSA), 1796237288400L, 52964); }        // dos cambios de actividad, una sesion

    public static void pruebaFase0E6() { dura(tiktok(SIN_PAUSA), 1796237374167L, 72195); }

    public static void pruebaFase0E7() {
        long inicio = 1796237691164L;
        for (SesionCerrada s : tiktok(SIN_PAUSA)) cierto(s.intervalo.inicio != inicio, "sin latido E7 no suma");
        SesionCerrada s = buscar(tiktok(inicio + 30000), inicio);
        igual(Cierre.LATIDO, s.cierre);
        igual(30000L, s.intervalo.duracion());
    }

    public static void pruebaFase0TotalTiktok() {
        List<SesionCerrada> l = tiktok(SIN_PAUSA);
        long total = 0;
        for (SesionCerrada s : l) total += s.intervalo.duracion();
        // E1..E6 + las cuatro aperturas cortas de A2c, A3a, A3b y A4
        igual(122615L + 61594 + 61411 + 31687 + 45547 + 52964 + 72195 + 590 + 618 + 1155 + 5929, total);
        igual(11, l.size());
    }

    /**
     * E6/E7 en el motor: consultar en trozos arbitrarios (cada consulta desde el cursor con >=, como queryEvents),
     * guardando y recargando todo el estado entre trozos como si el proceso muriera, da exactamente lo mismo que
     * procesarlo de una vez. Sin perdidas ni duplicados.
     */
    public static void pruebaFase0EnTrozosIgualQueDeUnaVez() {
        List<EventoUso> ev = Datos.sonda();
        long latido = 1796237691164L + 30000;
        Map<String, Long> m = new HashMap<>();
        m.put(TIKTOK, 0L);
        m.put("com.huawei.android.launcher", 0L);
        long fin = ev.get(ev.size() - 1).ts + 60000;
        ReconstructorSesiones r = new ReconstructorSesiones(m, latido, null);
        Lote.aplicar(new Cursor(0, null), r, ev, fin);
        List<SesionCerrada> deUnaVez = ordenar(r.tomarCerradas());
        cierto(deUnaVez.size() > 11, "tambien hay sesiones del launcher");

        long[] pasosMax = {1, 700, 5000, 15000, 120000};
        for (int semilla = 0; semilla < 20; semilla++) for (long pasoMax : pasosMax)
            igual(deUnaVez, ordenar(enTrozos(ev, m, latido, fin, new Random(semilla), pasoMax)));
    }

    private static List<SesionCerrada> enTrozos(List<EventoUso> ev, Map<String, Long> m, long latido, long fin, Random rnd, long pasoMax) {
        List<SesionCerrada> todas = new ArrayList<>();
        long cursorTs = 0;
        String borde = "";
        List<SesionAbierta> abiertas = new ArrayList<>();
        long ahora = ev.get(0).ts;
        while (true) {
            // "proceso nuevo": todo sale de lo guardado
            ReconstructorSesiones r = new ReconstructorSesiones(m, latido, abiertas);
            Cursor c = Cursor.desde(cursorTs, borde);
            List<EventoUso> consulta = new ArrayList<>();
            for (EventoUso e : ev) if (e.ts >= c.ts() && e.ts < ahora) consulta.add(e);
            Lote.aplicar(c, r, consulta, ahora);
            todas.addAll(r.tomarCerradas());
            cursorTs = c.ts();
            borde = c.bordeTexto();
            abiertas = new ArrayList<>();
            for (SesionAbierta a : r.abiertas())
                abiertas.add(new SesionAbierta(a.paquete, a.inicio, SesionAbierta.actividadesDe(a.actividadesTexto()), a.pausa));
            if (ahora >= fin) return todas;
            ahora = Math.min(fin, ahora + 1 + (long) (rnd.nextDouble() * pasoMax));
        }
    }

    private static List<SesionCerrada> ordenar(List<SesionCerrada> l) {
        List<SesionCerrada> r = new ArrayList<>(l);
        Collections.sort(r, new Comparator<SesionCerrada>() {
            @Override public int compare(SesionCerrada a, SesionCerrada b) {
                int c = a.paquete.compareTo(b.paquete);
                return c != 0 ? c : Long.compare(a.intervalo.inicio, b.intervalo.inicio);
            }
        });
        return r;
    }

    /** Nunca mas que el tiempo real: las sesiones de un paquete no se solapan entre si. */
    public static void pruebaFase0SinSolapes() {
        List<SesionCerrada> l = ordenar(tiktok(1796237691164L + 30000));
        for (int i = 1; i < l.size(); i++)
            cierto(l.get(i).intervalo.inicio >= l.get(i - 1).intervalo.fin, "solape entre " + l.get(i - 1) + " y " + l.get(i));
    }
}
