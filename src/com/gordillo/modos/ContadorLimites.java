package com.gordillo.modos;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;

import com.gordillo.modos.engine.Cadencia;
import com.gordillo.modos.engine.Ciclo;
import com.gordillo.modos.engine.ConfigRestringida;
import com.gordillo.modos.engine.EventoUso;
import com.gordillo.modos.engine.Formato;
import com.gordillo.modos.engine.Instantanea;
import com.gordillo.modos.engine.Lote;
import com.gordillo.modos.engine.MotorCiclos;
import com.gordillo.modos.engine.ReconstructorSesiones;
import com.gordillo.modos.engine.ReconstructorSesiones.SesionAbierta;
import com.gordillo.modos.engine.ReconstructorSesiones.SesionCerrada;
import com.gordillo.modos.engine.Reloj;
import com.gordillo.modos.engine.Transicion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Contador de uso y ciclos por app. Corre en su propio hilo "limites" dentro de MonitorService y solo con
 * Funciones.LIMITES activa.
 *
 * Cada consulta: queryEvents(cursor, ahora) -> ReconstructorSesiones -> MotorCiclos -> UNA transaccion con los
 * intervalos cerrados, las sesiones abiertas, el cursor, los ciclos y sus transiciones.
 *
 * Coste en reposo (R14):
 *  - El estado (configuracion, ciclos, sesiones abiertas, cursor, latido, pulso) vive en memoria; la base solo se lee
 *    al arrancar o cuando ControlLimites cambia la configuracion (versionConfig), y solo se escribe si algo cambia.
 *    Si una escritura falla, se vuelve a cargar todo de la base.
 *  - La cadencia la decide Cadencia: 5 s con una app contada delante, 15 s en reposo con la pantalla encendida y
 *    ninguna consulta con la pantalla apagada (salvo para cerrar la sesion abierta o desbloquear a su hora).
 *  - La base se cierra tras 60 s sin usarla y al quedarse sin consultas pendientes.
 * Latido cada 15 s mientras haya una app contada en primer plano (tras un reinicio la sesion se cierra en el). Pulso
 * del reloj en cada escritura, al apagar la pantalla, al apagar la tablet y cada 5 min con un ciclo bloqueado
 * (la espera sigue entre arranques, D3).
 * Fase 3: el bloqueo es simulado; solo se avisa ("se habria bloqueado").
 * Es el unico escritor del estado; ControlLimites solo cambia la configuracion deseada, con el mismo cerrojo, y
 * todos los accesos a limites.db van bajo ese cerrojo (el contador puede cerrar la base).
 * Nada de aqui toca las preferencias de los modos, y cualquier fallo se captura y se registra en Diag.
 */
final class ContadorLimites {
    static final long LATIDO_MS = 15000, PULSO_MS = 300000, CERRAR_DB_MS = 60000;
    /** Sin cursor (primera vez): se mira la ultima hora para encontrar una sesion ya abierta. */
    static final long VENTANA_INICIAL_MS = 3600000;
    /** Tras apagar la pantalla se espera a que el sistema registre SCREEN_NON_INTERACTIVE. */
    static final long TRAS_APAGAR_MS = 1500;
    static final Object CERROJO = new Object();
    private static final String CANAL = "limites";

    /** Sube con cada cambio de configuracion (bajo CERROJO); el contador recarga su estado al verlo. */
    private static volatile int versionConfig;
    private static volatile ContadorLimites actual;

    private final Context c;
    private HandlerThread hilo;
    private volatile Handler h;
    private volatile boolean activo;
    private BroadcastReceiver receptor;
    private String ultimoError = "";
    private long ultimoErrorWall;

    // ---- estado en memoria (solo en el hilo "limites", bajo CERROJO) ----
    private int versionCargada = -1;
    private Map<String, Long> observadas, contadas, altas;
    private Map<String, ConfigRestringida> deseada;
    private com.gordillo.modos.engine.Cursor cursor;
    private long latidoWall;
    private List<SesionAbierta> abiertas;
    private List<Ciclo> ciclos;
    private Reloj pulso;
    private int boot = Integer.MIN_VALUE;
    private long latidoEscrito, pulsoEscrito, dbUsadaElapsed = -1;
    private boolean pantalla = true, recienApagada, forzarPulso;
    /** Sin acceso a los datos de uso (D7): todas las restringidas bloqueadas hasta que vuelva. */
    private boolean sinUso;
    private static final int ID_SIN_USO = 999;

    ContadorLimites(Context c) { this.c = c.getApplicationContext(); }

    /** La llama ControlLimites (bajo CERROJO) tras cambiar la configuracion: el contador recarga y consulta ya. */
    static void configCambiada() {
        versionConfig++;
        ContadorLimites a = actual;
        if (a != null) a.reprogramar(0);
    }

    /** Arranca o para el hilo segun Funciones.LIMITES. Se llama desde el hilo principal. */
    void sincronizar() {
        boolean quiero = Funciones.activa(c, Funciones.LIMITES);
        if (quiero && hilo == null) {
            activo = true;
            hilo = new HandlerThread("limites");
            hilo.start();
            h = new Handler(hilo.getLooper());
            pantalla = c.getSystemService(PowerManager.class).isInteractive();
            receptor = new BroadcastReceiver() {
                @Override public void onReceive(Context x, Intent i) { alEvento(String.valueOf(i.getAction())); }
            };
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_SHUTDOWN);
            c.registerReceiver(receptor, f, null, h);   // se entrega en el hilo "limites"
            actual = this;
            h.post(tick);
            Diag.log(c, "LIMITES", "contador iniciado");
        } else if (!quiero && hilo != null) {
            detener();
            Diag.log(c, "LIMITES", "contador detenido");
        }
    }

    void detener() {
        activo = false;
        if (actual == this) actual = null;
        Bloqueo.publicar(null);   // sin contador no hay estado: un bloqueador que arranque espera a la primera
        if (hilo == null) return;
        try { c.unregisterReceiver(receptor); } catch (Exception ignored) {}
        receptor = null;
        h.removeCallbacksAndMessages(null);
        final HandlerThread viejo = hilo;
        h.post(new Runnable() { @Override public void run() { cerrarDb(); viejo.quit(); } });
        hilo = null;
        h = null;
    }

    /** En el hilo "limites". */
    private void alEvento(String accion) {
        switch (accion) {
            case Intent.ACTION_SCREEN_ON: pantalla = true; reprogramar(0); break;
            case Intent.ACTION_SCREEN_OFF: pantalla = false; recienApagada = true; reprogramar(TRAS_APAGAR_MS); break;
            case Intent.ACTION_SHUTDOWN: forzarPulso = true; reprogramar(0); break;
            default: break;
        }
    }

    private void reprogramar(long ms) {
        Handler hh = h;
        if (!activo || hh == null) return;
        hh.removeCallbacks(tick);
        hh.postDelayed(tick, ms);
    }

    // ---- salud (fase 7, D41): se escriben en el hilo "limites" y solo se leen desde Salud ----
    private static long sPasos, sFallos, sMaxMs, sUltimoWall = -1, sCursorTs = -1, sLatidoWall = -1;
    private static int sBloqueados = -1;

    /** Resumen para la linea SALUD desde la anterior; reinicia los contadores de pasos. */
    static synchronized String tomarSalud() {
        if (actual == null) return "contador=parado";
        long w = System.currentTimeMillis();
        String r = "pasos=" + sPasos + " fallos=" + sFallos + " max_ms=" + sMaxMs
                + " ult_paso_s=" + edad(w, sUltimoWall) + " cursor_s=" + edad(w, sCursorTs)
                + " latido_s=" + edad(w, sLatidoWall) + " bloqueados=" + sBloqueados;
        sPasos = 0; sFallos = 0; sMaxMs = 0;
        return r;
    }

    private static long edad(long w, long ts) { return ts > 0 ? (w - ts) / 1000 : -1; }

    private static synchronized void anotarPaso(long ms, boolean fallo, long cursorTs, long latido, int bloqueados) {
        sPasos++;
        if (fallo) sFallos++;
        if (ms > sMaxMs) sMaxMs = ms;
        sUltimoWall = System.currentTimeMillis();
        sCursorTs = cursorTs;
        sLatidoWall = latido;
        sBloqueados = bloqueados;
    }

    /** En el hilo "limites", tras cada paso. Nunca lanza. */
    private void anotarSalud(long t0, boolean fallo) {
        try {
            int b = -1;
            if (ciclos != null) { b = 0; for (Ciclo k : ciclos) if (k.estado == Ciclo.Estado.BLOQUEADO) b++; }
            anotarPaso(SystemClock.uptimeMillis() - t0, fallo, cursor != null ? cursor.ts() : -1, latidoWall, b);
        } catch (Throwable ignored) {}
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long siguiente = Cadencia.REPOSO_MS;
            long t0 = SystemClock.uptimeMillis();
            boolean fallo = false;
            try {
                siguiente = paso();
            } catch (Throwable t) {
                fallo = true;
                versionCargada = -1;   // la memoria puede ir por delante de la base: se recarga
                // Una excepcion no capturada mataria el proceso y con el los modos: se registra y se sigue
                String m = String.valueOf(t);
                long w = System.currentTimeMillis();
                if (!m.equals(ultimoError) || w - ultimoErrorWall > 300000) {
                    ultimoError = m;
                    ultimoErrorWall = w;
                    Diag.error(c, "LIMITES", "fallo en el contador", t);
                }
            } finally {
                anotarSalud(t0, fallo);
                Handler hh = h;
                if (activo && hh != null) {
                    hh.removeCallbacks(this);
                    if (siguiente != Cadencia.SIN_CONSULTA) hh.postDelayed(this, siguiente);
                }
            }
        }
    };

    /** Una consulta. Devuelve los ms hasta la siguiente, o Cadencia.SIN_CONSULTA. */
    private long paso() {
        List<Transicion> avisos;
        long siguiente;
        synchronized (CERROJO) {
            long ahora = System.currentTimeMillis();
            if (boot == Integer.MIN_VALUE) boot = boot(c);   // no cambia mientras viva el proceso
            Reloj reloj = new Reloj(ahora, SystemClock.elapsedRealtime(), boot);
            if (versionCargada != versionConfig) cargar(ahora);
            // D19: la primera instantanea sale de lo guardado, antes de consultar (el bloqueador espera por ella)
            if (Bloqueo.actual() == null) Bloqueo.publicar(Instantanea.de(ciclos, deseada.keySet(), null, false, reloj));
            // D7: sin acceso a los datos de uso no se puede contar: todas las restringidas quedan bloqueadas. No se
            // consulta (el cursor no avanza), asi que al volver el acceso se recupera lo ocurrido de forma retroactiva
            if (!deseada.isEmpty() && !Reparacion.accesoUso(c)) {
                Bloqueo.publicar(Instantanea.de(ciclos, deseada.keySet(), null, true, reloj));
                if (!sinUso) { sinUso = true; Diag.log(c, "LIMITES", "sin acceso a uso: restringidas bloqueadas (D7)"); avisoSinUso(true); }
                cerrarDb();
                return pantalla ? Cadencia.REPOSO_MS : Cadencia.SIN_CONSULTA;
            }
            if (sinUso) { sinUso = false; Diag.log(c, "LIMITES", "acceso a uso recuperado"); avisoSinUso(false); }
            if (contadas.isEmpty() && ciclos.isEmpty()) {
                cerrarDb();
                return Cadencia.SIN_CONSULTA;   // nada que contar: configCambiada() lo despierta
            }

            UsageEvents ue = c.getSystemService(UsageStatsManager.class).queryEvents(cursor.ts(), ahora);
            if (ue == null) return Cadencia.REPOSO_MS;   // antes del primer desbloqueo no hay eventos
            List<EventoUso> eventos = new ArrayList<>();
            UsageEvents.Event e = new UsageEvents.Event();
            while (ue.hasNextEvent()) {
                ue.getNextEvent(e);
                eventos.add(new EventoUso(e.getTimeStamp(), tipo(e.getEventType()), e.getPackageName(), e.getClassName()));
            }
            ReconstructorSesiones r = new ReconstructorSesiones(contadas, latidoWall, abiertas);
            int nuevos = Lote.aplicar(cursor, r, eventos, ahora);
            // Respaldo: si hubo un reinicio y no llego DEVICE_STARTUP, lo abierto antes del arranque se cierra en el latido
            r.cerrarAnterioresA(reloj.arranqueWall());
            List<SesionCerrada> cerradas = r.tomarCerradas();
            List<SesionAbierta> nuevasAbiertas = r.abiertas();

            // ---- ciclos ----
            MotorCiclos motor = new MotorCiclos(ciclos, deseada);
            motor.sincronizar(altas, reloj);
            final Reloj pulsoAntes = pulso;
            boolean otroArranque = pulsoAntes != null && pulsoAntes.boot != reloj.boot;
            if (otroArranque) motor.cambioDeArranque(pulsoAntes, reloj);
            List<SesionCerrada> ordenadas = new ArrayList<>(cerradas);
            Collections.sort(ordenadas, new Comparator<SesionCerrada>() {
                @Override public int compare(SesionCerrada a, SesionCerrada b) { return Long.compare(a.intervalo.inicio, b.intervalo.inicio); }
            });
            // Restringidas y habitos mezclados en orden de inicio: cada tramo cae en el ciclo que le toca (D18)
            Set<String> habitosCiclos = motor.habitos(false);
            int cerradasMotor = 0;
            for (SesionCerrada s : ordenadas)
                if (deseada.containsKey(s.paquete) || habitosCiclos.contains(s.paquete)) {
                    motor.aplicarCerrado(s.paquete, s.intervalo, reloj);
                    cerradasMotor++;
                }
            for (SesionAbierta a : nuevasAbiertas)
                if ((deseada.containsKey(a.paquete) || habitosCiclos.contains(a.paquete)) && a.pausa == ReconstructorSesiones.SIN_PAUSA)
                    motor.aplicarAbierto(a.paquete, a.inicio, a.finProvisional(ahora), reloj);
            motor.avanzar(reloj);
            List<Transicion> trans = motor.tomarTransiciones();
            boolean hayBloqueo = false;
            for (Ciclo k : motor.ciclos().values()) hayBloqueo |= k.estado == Ciclo.Estado.BLOQUEADO;
            boolean ciclosCambian = !trans.isEmpty() || cerradasMotor > 0 || otroArranque;

            // Delante cuenta una observada, una restringida o un habito de una app bloqueada; un habito fuera de
            // bloqueo se registra pero no acelera la cadencia ni escribe latidos
            Set<String> habitosBloqueo = motor.habitos(true);
            boolean delante = false;
            for (SesionAbierta a : nuevasAbiertas)
                if (a.pausa == ReconstructorSesiones.SIN_PAUSA && (observadas.containsKey(a.paquete)
                        || deseada.containsKey(a.paquete) || habitosBloqueo.contains(a.paquete))) delante = true;
            boolean latido = delante && ahora - latidoEscrito >= LATIDO_MS;
            boolean pulsoToca = pulso == null || otroArranque || forzarPulso || recienApagada
                    || (hayBloqueo && ahora - pulsoEscrito >= PULSO_MS);
            if (nuevos > 0 || !cerradas.isEmpty() || latido || ciclosCambian || pulsoToca) {
                SQLiteDatabase db = db();
                db.beginTransaction();
                try {
                    for (SesionCerrada s : cerradas) {
                        ContentValues v = new ContentValues();
                        v.put("paquete", s.paquete);
                        v.put("inicio_wall", s.intervalo.inicio);
                        v.put("fin_wall", s.intervalo.fin);
                        v.put("cierre", s.cierre.name());
                        db.insertWithOnConflict("intervalo", null, v, SQLiteDatabase.CONFLICT_IGNORE);
                    }
                    db.delete("sesion_abierta", null, null);
                    for (SesionAbierta a : nuevasAbiertas) {
                        ContentValues v = new ContentValues();
                        v.put("paquete", a.paquete);
                        v.put("inicio_wall", a.inicio);
                        v.put("actividades", a.actividadesTexto());
                        if (a.pausa != ReconstructorSesiones.SIN_PAUSA) v.put("pausa_wall", a.pausa);
                        db.insert("sesion_abierta", null, v);
                    }
                    ponerMeta(db, "cursor_ts", String.valueOf(cursor.ts()));
                    ponerMeta(db, "cursor_borde", cursor.bordeTexto());
                    if (latido) {
                        ponerMeta(db, "latido_wall", String.valueOf(ahora));
                        ponerMeta(db, "latido_elapsed", String.valueOf(reloj.elapsed));
                        ponerMeta(db, "latido_boot", String.valueOf(reloj.boot));
                    }
                    if (ciclosCambian) guardarCiclos(db, motor.ciclos().values());
                    for (Transicion t : trans) {
                        ContentValues v = new ContentValues();
                        v.put("paquete", t.paquete);
                        v.put("ciclo", t.ciclo);
                        v.put("tipo", t.tipo.name());
                        v.put("wall", t.wall);
                        v.put("detalle", t.detalle);
                        v.put("detectada_wall", ahora);
                        db.insert("transicion", null, v);
                    }
                    // El pulso va en cada escritura: es la ultima lectura del reloj de este arranque
                    ponerMeta(db, "pulso_wall", String.valueOf(reloj.wall));
                    ponerMeta(db, "pulso_elapsed", String.valueOf(reloj.elapsed));
                    ponerMeta(db, "pulso_boot", String.valueOf(reloj.boot));
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
                // Escrito: la memoria pasa a reflejar lo guardado
                if (latido) { latidoEscrito = ahora; latidoWall = ahora; }
                pulsoEscrito = ahora;
                pulso = reloj;
                forzarPulso = false;
                recienApagada = false;
                for (SesionCerrada s : cerradas)
                    Diag.log(c, "SESION", s.paquete + " inicio=" + s.intervalo.inicio + " fin=" + s.intervalo.fin
                            + " dur=" + seg(s.intervalo.duracion()) + " cierre=" + s.cierre);
                if (otroArranque) Diag.log(c, "CICLO", "otro arranque: pulso anterior " + pulsoAntes + ", ahora " + reloj);
            }
            abiertas = nuevasAbiertas;
            ciclos = new ArrayList<>(motor.ciclos().values());
            // Los habitos dependen de los ciclos. Su "desde" nunca avanza mientras sigan contados: si avanzara con el
            // ciclo nuevo, la sesion abierta que acaba de desbloquear quedaria recortada en el registro de intervalos
            Map<String, Long> nuevas = contadas(observadas, altas, ciclos);
            for (Map.Entry<String, Long> n : nuevas.entrySet()) {
                Long antes = contadas.get(n.getKey());
                if (antes != null && antes < n.getValue() && !observadas.containsKey(n.getKey()) && !altas.containsKey(n.getKey()))
                    n.setValue(antes);
            }
            contadas = nuevas;
            avisos = trans;
            // Fase 5: instantanea para el bloqueo (D19) y lo que le queda a la restringida de delante (D20)
            Set<String> restringidasDelante = new LinkedHashSet<>();
            long restanteDelante = Cadencia.SIN_LIMITE_DELANTE;
            for (SesionAbierta a : nuevasAbiertas) {
                if (a.pausa != ReconstructorSesiones.SIN_PAUSA || !deseada.containsKey(a.paquete)) continue;
                restringidasDelante.add(a.paquete);
                Ciclo k = motor.ciclos().get(a.paquete);
                if (k == null || k.estado != Ciclo.Estado.DISPONIBLE) continue;
                long falta = MotorCiclos.restante(k, a.inicio, ahora);
                restanteDelante = restanteDelante < 0 ? falta : Math.min(restanteDelante, falta);
            }
            Bloqueo.publicar(Instantanea.de(ciclos, deseada.keySet(), restringidasDelante, false, reloj));
            siguiente = Cadencia.siguiente(pantalla, delante, ciclos, reloj, restanteDelante);
            // D26: sin Guardian, el respaldo solo ve lo de delante por el contador: cadencia rapida mientras haya bloqueos
            if (pantalla && hayBloqueo && !GuardianService.conectado() && Funciones.activa(c, Funciones.BLOQUEO))
                siguiente = siguiente == Cadencia.SIN_CONSULTA ? Cadencia.RAPIDA_MS : Math.min(siguiente, Cadencia.RAPIDA_MS);
            if (siguiente == Cadencia.SIN_CONSULTA || SystemClock.elapsedRealtime() - dbUsadaElapsed >= CERRAR_DB_MS) cerrarDb();
        }
        for (Transicion t : avisos) {
            Diag.log(c, "CICLO", t.toString() + " retraso=" + seg(Math.max(0, System.currentTimeMillis() - t.wall)));
            notificar(t);
        }
        return siguiente;
    }

    /** Carga de la base todo el estado en memoria (al arrancar, tras un cambio de configuracion o un fallo). */
    private void cargar(long ahora) {
        int v = versionConfig;
        SQLiteDatabase db = db();
        Map<String, Long> obs = observadas(db);
        Map<String, Long> al = new LinkedHashMap<>();
        Map<String, ConfigRestringida> des = deseada(db, al);
        cursor = com.gordillo.modos.engine.Cursor.desde(metaLong(db, "cursor_ts", ahora - VENTANA_INICIAL_MS), meta(db, "cursor_borde", ""));
        latidoWall = metaLong(db, "latido_wall", ReconstructorSesiones.SIN_PAUSA);
        abiertas = abiertas(db);
        ciclos = ciclos(db);
        pulso = pulso(db);
        observadas = obs;
        contadas = contadas(obs, al, ciclos);
        altas = al;
        deseada = des;
        versionCargada = v;
    }

    /**
     * Apps cuyas sesiones se reconstruyen, con el instante desde el que cuentan: observadas, restringidas (desde su
     * alta) y los habitos de las reglas congeladas de cualquier ciclo (desde el inicio del ciclo mas antiguo que los
     * usa; el motor solo los suma dentro del bloqueo). Se incluyen tambien los de ciclos aun disponibles para no
     * perder el habito si el bloqueo y el habito llegan en el mismo lote (proceso muerto, D17).
     */
    static Map<String, Long> contadas(Map<String, Long> obs, Map<String, Long> altas, List<Ciclo> ciclos) {
        Map<String, Long> cont = new LinkedHashMap<>(obs);
        for (Map.Entry<String, Long> a : altas.entrySet()) minimo(cont, a.getKey(), a.getValue());
        for (Ciclo k : ciclos) for (String h : k.config.reglas.keySet()) minimo(cont, h, k.inicio);
        return cont;
    }

    private static void minimo(Map<String, Long> m, String k, long v) {
        Long o = m.get(k);
        m.put(k, o == null ? v : Math.min(o, v));
    }

    /** La base, abierta si hacia falta; anota cuando se uso. Solo bajo CERROJO. */
    private SQLiteDatabase db() {
        dbUsadaElapsed = SystemClock.elapsedRealtime();
        return LimitesDb.get(c).getWritableDatabase();
    }

    /** Libera la conexion (memoria de SQLite); quien la necesite la vuelve a abrir. Sin efecto si ya esta cerrada. */
    private void cerrarDb() {
        synchronized (CERROJO) {
            LimitesDb.get(c).close();
            dbUsadaElapsed = -1;
        }
    }

    /** Traduce las constantes de UsageEvents.Event a los tipos del motor. */
    static EventoUso.Tipo tipo(int t) {
        switch (t) {
            case UsageEvents.Event.ACTIVITY_RESUMED: return EventoUso.Tipo.RESUMED;
            case UsageEvents.Event.ACTIVITY_PAUSED: return EventoUso.Tipo.PAUSED;
            case UsageEvents.Event.ACTIVITY_STOPPED: return EventoUso.Tipo.STOPPED;
            case UsageEvents.Event.SCREEN_NON_INTERACTIVE: return EventoUso.Tipo.PANTALLA_APAGADA;
            case UsageEvents.Event.DEVICE_SHUTDOWN: return EventoUso.Tipo.APAGADO;
            case UsageEvents.Event.DEVICE_STARTUP: return EventoUso.Tipo.ARRANQUE;
            default: return EventoUso.Tipo.OTRO;
        }
    }

    // ---------- avisos (D11, D13, D29; textos definitivos en la fase 6, D38) ----------

    private void notificar(Transicion t) {
        // D29: con el bloqueo real encendido el aviso dice hasta cuando; si no, sigue siendo simulado
        boolean real = Funciones.activa(c, Funciones.BLOQUEO);
        Ciclo k = ciclo(t.paquete);
        String app = nombre(c, t.paquete), titulo, texto = real ? null : "Bloqueo simulado · ciclo " + t.ciclo;
        java.util.List<String> abrir = new ArrayList<>();
        switch (t.tipo) {
            case AVISO:
                titulo = "Quedan 2 min de " + app;
                if (real && k != null) texto = "Después se bloquea durante " + Formato.duracion(k.config.esperaMs);
                break;
            case BLOQUEO: {
                if (!real) { titulo = app + " se habría bloqueado"; break; }
                String espera = campo(t.detalle, "espera"), limite = campo(t.detalle, "limite");
                long fin = t.wall + (espera == null ? 0 : Long.parseLong(espera));
                titulo = app + " bloqueada hasta las " + LimitesUi.hora(fin);
                texto = "Has usado tu límite" + (limite == null ? "" : " de " + Formato.duracion(Long.parseLong(limite)));
                if (k != null && !k.config.reglas.isEmpty()) {
                    StringBuilder sb = new StringBuilder(texto).append(". O antes, con ");
                    boolean primera = true;
                    for (Map.Entry<String, Long> r : k.config.reglas.entrySet()) {
                        sb.append(primera ? "" : " y ").append(nombre(c, r.getKey())).append(' ').append(Formato.duracion(r.getValue()));
                        primera = false;
                        abrir.add(r.getKey());
                    }
                    texto = sb.toString();
                }
                break;
            }
            case REGLA_CUMPLIDA: {
                // detalle: "habito=<paquete> objetivo=<ms> faltan=<habito>=<ms>,... | -"
                String habito = campo(t.detalle, "habito"), faltan = campo(t.detalle, "faltan");
                titulo = nombre(c, habito) + " cumplido para " + app;
                if (faltan != null && !faltan.equals("-")) {
                    StringBuilder sb = new StringBuilder("Falta: ");
                    for (String f : faltan.split(",")) {
                        int i = f.lastIndexOf('=');
                        if (i <= 0) continue;
                        if (sb.length() > 7) sb.append(", ");
                        sb.append(nombre(c, f.substring(0, i))).append(' ').append(Formato.duracion(Long.parseLong(f.substring(i + 1))));
                        abrir.add(f.substring(0, i));
                    }
                    texto = sb.toString();
                } else texto = "Hábitos cumplidos";
                break;
            }
            case DESBLOQUEO:
                titulo = app + " vuelve a estar disponible";
                texto = t.detalle.contains("habitos") ? "Hábitos cumplidos" : "Espera cumplida";
                break;
            default: return;
        }
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CANAL, "Limites de uso", NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent pi = PendingIntent.getActivity(c, 0, new Intent(c, LimitesActivity.class), PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = new Notification.Builder(c, CANAL).setSmallIcon(R.drawable.ic_timer)
                    .setContentTitle(titulo)
                    .setContentIntent(pi).setAutoCancel(true);
            if (texto != null) b.setContentText(texto).setStyle(new Notification.BigTextStyle().bigText(texto));
            int n = 0;
            for (String h : abrir) {   // D38: «Abrir <hábito>» (como mucho dos botones)
                if (n == 2) break;
                Intent i = LimitesUi.abrir(c, h);
                if (i == null) continue;
                PendingIntent ph = PendingIntent.getActivity(c, h.hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                b.addAction(new Notification.Action.Builder(null, "Abrir " + nombre(c, h), ph).build());
                n++;
            }
            nm.notify(1000 + (t.paquete.hashCode() & 0xFFFF), b.build());
        } catch (Exception ex) {
            Diag.error(c, "LIMITES", "no se pudo notificar " + t, ex);
        }
    }

    /** Ciclo actual en memoria de la app (para los textos de los avisos), o null. */
    private Ciclo ciclo(String paquete) {
        if (ciclos != null) for (Ciclo k : ciclos) if (k.paquete.equals(paquete)) return k;
        return null;
    }

    /** Notificacion fija mientras falte el acceso a uso (D7); se quita al recuperarlo. */
    private void avisoSinUso(boolean mostrar) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (!mostrar) { nm.cancel(ID_SIN_USO); return; }
            nm.createNotificationChannel(new NotificationChannel(CANAL, "Limites de uso", NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent pi = PendingIntent.getActivity(c, 1, new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS), PendingIntent.FLAG_IMMUTABLE);
            nm.notify(ID_SIN_USO, new Notification.Builder(c, CANAL).setSmallIcon(R.drawable.ic_timer)
                    .setContentTitle("Modos no tiene acceso a los datos de uso")
                    .setContentText("Las apps restringidas quedan bloqueadas hasta que se conceda. Toca para concederlo")
                    .setContentIntent(pi).setOngoing(true).build());
        } catch (Exception e) {
            Diag.error(c, "LIMITES", "no se pudo avisar del acceso a uso", e);
        }
    }

    /** Valor de "clave=valor" en un detalle separado por espacios, o null. */
    static String campo(String detalle, String clave) {
        for (String p : detalle.split(" ")) if (p.startsWith(clave + "=")) return p.substring(clave.length() + 1);
        return null;
    }

    static String minutos(long ms) {
        return ms >= 60000 ? String.format(Locale.US, "%d min", (ms + 59999) / 60000) : String.format(Locale.US, "%d s", (ms + 999) / 1000);
    }

    static String nombre(Context c, String paquete) {
        try { return String.valueOf(c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(paquete, 0))); }
        catch (Exception e) { return paquete; }
    }

    // ---------- acceso a la base (tambien lo usa ControlLimites) ----------

    static Map<String, Long> observadas(SQLiteDatabase db) {
        Map<String, Long> m = new LinkedHashMap<>();
        try (Cursor k = db.rawQuery("SELECT paquete, desde_wall FROM observada ORDER BY paquete", null)) {
            while (k.moveToNext()) m.put(k.getString(0), k.getLong(1));
        }
        return m;
    }

    /** Configuracion deseada de las restringidas, con sus reglas; rellena altas (paquete -> alta_wall). */
    static Map<String, ConfigRestringida> deseada(SQLiteDatabase db, Map<String, Long> altas) {
        Map<String, Map<String, Long>> reglas = new LinkedHashMap<>();
        try (Cursor k = db.rawQuery("SELECT restringida, habito, objetivo_ms FROM regla ORDER BY restringida, habito", null)) {
            while (k.moveToNext()) {
                Map<String, Long> m = reglas.get(k.getString(0));
                if (m == null) reglas.put(k.getString(0), m = new LinkedHashMap<>());
                m.put(k.getString(1), k.getLong(2));
            }
        }
        Map<String, ConfigRestringida> r = new LinkedHashMap<>();
        try (Cursor k = db.rawQuery("SELECT paquete, limite_ms, espera_ms, alta_wall FROM restringida ORDER BY paquete", null)) {
            while (k.moveToNext()) {
                r.put(k.getString(0), new ConfigRestringida(k.getString(0), k.getLong(1), k.getLong(2), reglas.get(k.getString(0))));
                if (altas != null) altas.put(k.getString(0), k.getLong(3));
            }
        }
        return r;
    }

    static Set<String> habitos(SQLiteDatabase db) {
        Set<String> s = new LinkedHashSet<>();
        try (Cursor k = db.rawQuery("SELECT paquete FROM habito ORDER BY paquete", null)) {
            while (k.moveToNext()) s.add(k.getString(0));
        }
        return s;
    }

    static List<Ciclo> ciclos(SQLiteDatabase db) {
        List<Ciclo> l = new ArrayList<>();
        try (Cursor k = db.rawQuery("SELECT paquete, numero, estado, inicio_wall, consumo_ms, avisado, bloqueado_wall,"
                + " ancla_wall, ancla_elapsed, ancla_boot, espera_base_ms, limite_ms, espera_ms, reglas, progreso, cumplidas"
                + " FROM ciclo", null)) {
            while (k.moveToNext()) {
                ConfigRestringida cfg = new ConfigRestringida(k.getString(0), k.getLong(11), k.getLong(12),
                        ConfigRestringida.reglasDe(k.getString(13)));
                Ciclo ci = new Ciclo(k.getString(0), k.getInt(1), k.getLong(3), cfg);
                ci.estado = Ciclo.Estado.valueOf(k.getString(2));
                ci.consumo = k.getLong(4);
                ci.avisado = k.getInt(5) != 0;
                ci.bloqueadoEn = k.isNull(6) ? Ciclo.NUNCA : k.getLong(6);
                if (!k.isNull(7)) ci.ancla = new Reloj(k.getLong(7), k.getLong(8), k.getInt(9));
                ci.esperaBase = k.getLong(10);
                ci.progresoDe(k.getString(14));
                ci.cumplidasDe(k.getString(15));
                l.add(ci);
            }
        }
        return l;
    }

    private static void guardarCiclos(SQLiteDatabase db, Iterable<Ciclo> ciclos) {
        db.delete("ciclo", null, null);
        for (Ciclo k : ciclos) {
            ContentValues v = new ContentValues();
            v.put("paquete", k.paquete);
            v.put("numero", k.numero);
            v.put("estado", k.estado.name());
            v.put("inicio_wall", k.inicio);
            v.put("consumo_ms", k.consumo);
            v.put("avisado", k.avisado ? 1 : 0);
            if (k.bloqueadoEn != Ciclo.NUNCA) v.put("bloqueado_wall", k.bloqueadoEn);
            if (k.ancla != null) {
                v.put("ancla_wall", k.ancla.wall);
                v.put("ancla_elapsed", k.ancla.elapsed);
                v.put("ancla_boot", k.ancla.boot);
            }
            v.put("espera_base_ms", k.esperaBase);
            v.put("limite_ms", k.config.limiteMs);
            v.put("espera_ms", k.config.esperaMs);
            v.put("reglas", k.config.reglasTexto());
            v.put("progreso", k.progresoTexto());
            v.put("cumplidas", k.cumplidasTexto());
            db.insert("ciclo", null, v);
        }
    }

    static List<SesionAbierta> abiertas(SQLiteDatabase db) {
        List<SesionAbierta> l = new ArrayList<>();
        try (Cursor k = db.rawQuery("SELECT paquete, inicio_wall, actividades, pausa_wall FROM sesion_abierta", null)) {
            while (k.moveToNext())
                l.add(new SesionAbierta(k.getString(0), k.getLong(1), SesionAbierta.actividadesDe(k.getString(2)),
                        k.isNull(3) ? ReconstructorSesiones.SIN_PAUSA : k.getLong(3)));
        }
        return l;
    }

    static Reloj pulso(SQLiteDatabase db) {
        String w = meta(db, "pulso_wall", null), e = meta(db, "pulso_elapsed", null), b = meta(db, "pulso_boot", null);
        if (w == null || e == null || b == null) return null;
        try { return new Reloj(Long.parseLong(w), Long.parseLong(e), Integer.parseInt(b)); }
        catch (NumberFormatException x) { return null; }
    }

    static String meta(SQLiteDatabase db, String clave, String porDefecto) {
        try (Cursor k = db.rawQuery("SELECT valor FROM meta WHERE clave=?", new String[]{clave})) {
            return k.moveToFirst() ? k.getString(0) : porDefecto;
        }
    }

    static long metaLong(SQLiteDatabase db, String clave, long porDefecto) {
        String v = meta(db, clave, null);
        try { return v == null ? porDefecto : Long.parseLong(v); } catch (NumberFormatException e) { return porDefecto; }
    }

    static void ponerMeta(SQLiteDatabase db, String clave, String valor) {
        ContentValues v = new ContentValues();
        v.put("clave", clave);
        v.put("valor", valor);
        db.insertWithOnConflict("meta", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    static int boot(Context c) { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1); }

    static Reloj reloj(Context c) { return new Reloj(System.currentTimeMillis(), SystemClock.elapsedRealtime(), boot(c)); }

    static String seg(long ms) { return String.format(Locale.US, "%.1fs", ms / 1000.0); }
}
