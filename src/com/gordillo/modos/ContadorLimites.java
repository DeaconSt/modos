package com.gordillo.modos;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.provider.Settings;

import com.gordillo.modos.engine.Ciclo;
import com.gordillo.modos.engine.ConfigRestringida;
import com.gordillo.modos.engine.EventoUso;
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
 * Cada 5 s: queryEvents(cursor, ahora) -> ReconstructorSesiones -> MotorCiclos -> UNA transaccion con los intervalos
 * cerrados, las sesiones abiertas, el cursor, los ciclos y sus transiciones. Latido cada 15 s mientras haya una
 * app contada en primer plano (tras un reinicio la sesion se cierra en el); pulso del reloj cada 60 s mientras haya
 * un ciclo bloqueado (la espera sigue entre arranques, D3).
 * Fase 3: el bloqueo es simulado; solo se avisa ("se habria bloqueado").
 * Es el unico escritor del estado; ControlLimites solo cambia la configuracion deseada, con el mismo cerrojo.
 * Nada de aqui toca las preferencias de los modos, y cualquier fallo se captura y se registra en Diag.
 */
final class ContadorLimites {
    static final long PERIODO_MS = 5000, LATIDO_MS = 15000, PULSO_MS = 60000;
    /** Sin cursor (primera vez): se mira la ultima hora para encontrar una sesion ya abierta. */
    static final long VENTANA_INICIAL_MS = 3600000;
    static final Object CERROJO = new Object();
    private static final String CANAL = "limites";

    private final Context c;
    private HandlerThread hilo;
    private volatile Handler h;
    private volatile boolean activo;
    private long latidoEscrito, pulsoEscrito;
    private String ultimoError = "";
    private long ultimoErrorWall;

    ContadorLimites(Context c) { this.c = c.getApplicationContext(); }

    /** Arranca o para el hilo segun Funciones.LIMITES. Se llama desde el hilo principal. */
    void sincronizar() {
        boolean quiero = Funciones.activa(c, Funciones.LIMITES);
        if (quiero && hilo == null) {
            activo = true;
            hilo = new HandlerThread("limites");
            hilo.start();
            h = new Handler(hilo.getLooper());
            h.post(tick);
            Diag.log(c, "LIMITES", "contador iniciado");
        } else if (!quiero && hilo != null) {
            detener();
            Diag.log(c, "LIMITES", "contador detenido");
        }
    }

    void detener() {
        activo = false;
        if (hilo == null) return;
        h.removeCallbacksAndMessages(null);
        hilo.quitSafely();   // si esta en mitad de una transaccion, la termina
        hilo = null;
        h = null;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            try {
                paso();
            } catch (Throwable t) {
                // Una excepcion no capturada mataria el proceso y con el los modos: se registra y se sigue
                String m = String.valueOf(t);
                long w = System.currentTimeMillis();
                if (!m.equals(ultimoError) || w - ultimoErrorWall > 300000) {
                    ultimoError = m;
                    ultimoErrorWall = w;
                    Diag.error(c, "LIMITES", "fallo en el contador", t);
                }
            } finally {
                Handler hh = h;
                if (activo && hh != null) hh.postDelayed(this, PERIODO_MS);
            }
        }
    };

    private void paso() {
        List<Transicion> avisos;
        synchronized (CERROJO) {
            SQLiteDatabase db = LimitesDb.get(c).getWritableDatabase();
            Map<String, Long> obs = observadas(db);
            Map<String, Long> altas = new LinkedHashMap<>();
            Map<String, ConfigRestringida> deseada = deseada(db, altas);
            if (obs.isEmpty() && deseada.isEmpty()) return;
            // Se cuentan las observadas y las restringidas (desde su alta)
            Map<String, Long> contadas = new LinkedHashMap<>(obs);
            for (Map.Entry<String, Long> a : altas.entrySet()) {
                Long o = contadas.get(a.getKey());
                contadas.put(a.getKey(), o == null ? a.getValue() : Math.min(o, a.getValue()));
            }

            long ahora = System.currentTimeMillis();
            Reloj reloj = new Reloj(ahora, SystemClock.elapsedRealtime(), boot(c));
            com.gordillo.modos.engine.Cursor cursor = com.gordillo.modos.engine.Cursor.desde(
                    metaLong(db, "cursor_ts", ahora - VENTANA_INICIAL_MS), meta(db, "cursor_borde", ""));
            ReconstructorSesiones r = new ReconstructorSesiones(contadas, metaLong(db, "latido_wall", ReconstructorSesiones.SIN_PAUSA),
                    abiertas(db));

            UsageEvents ue = c.getSystemService(UsageStatsManager.class).queryEvents(cursor.ts(), ahora);
            if (ue == null) return;   // antes del primer desbloqueo no hay eventos
            List<EventoUso> eventos = new ArrayList<>();
            UsageEvents.Event e = new UsageEvents.Event();
            while (ue.hasNextEvent()) {
                ue.getNextEvent(e);
                eventos.add(new EventoUso(e.getTimeStamp(), tipo(e.getEventType()), e.getPackageName(), e.getClassName()));
            }
            int nuevos = Lote.aplicar(cursor, r, eventos, ahora);
            // Respaldo: si hubo un reinicio y no llego DEVICE_STARTUP, lo abierto antes del arranque se cierra en el latido
            r.cerrarAnterioresA(reloj.arranqueWall());
            List<SesionCerrada> cerradas = r.tomarCerradas();
            List<SesionAbierta> abiertas = r.abiertas();

            // ---- ciclos ----
            MotorCiclos motor = new MotorCiclos(ciclos(db), deseada);
            motor.sincronizar(altas, reloj);
            Reloj pulso = pulso(db);
            boolean otroArranque = pulso != null && pulso.boot != reloj.boot;
            if (otroArranque) motor.cambioDeArranque(pulso, reloj);
            List<SesionCerrada> ordenadas = new ArrayList<>(cerradas);
            Collections.sort(ordenadas, new Comparator<SesionCerrada>() {
                @Override public int compare(SesionCerrada a, SesionCerrada b) { return Long.compare(a.intervalo.inicio, b.intervalo.inicio); }
            });
            int cerradasRestringidas = 0;
            for (SesionCerrada s : ordenadas)
                if (deseada.containsKey(s.paquete)) { motor.aplicarCerrado(s.paquete, s.intervalo, reloj); cerradasRestringidas++; }
            for (SesionAbierta a : abiertas)
                if (deseada.containsKey(a.paquete) && a.pausa == ReconstructorSesiones.SIN_PAUSA)
                    motor.aplicarAbierto(a.paquete, a.inicio, a.finProvisional(ahora), reloj);
            motor.avanzar(reloj);
            List<Transicion> trans = motor.tomarTransiciones();
            boolean hayBloqueo = false;
            for (Ciclo k : motor.ciclos().values()) hayBloqueo |= k.estado == Ciclo.Estado.BLOQUEADO;
            boolean ciclosCambian = !trans.isEmpty() || cerradasRestringidas > 0 || otroArranque;

            boolean latido = r.hayObservadaEnPrimerPlano() && ahora - latidoEscrito >= LATIDO_MS;
            boolean pulsoToca = pulso == null || otroArranque || (hayBloqueo && ahora - pulsoEscrito >= PULSO_MS);
            if (nuevos == 0 && cerradas.isEmpty() && !latido && !ciclosCambian && !pulsoToca) return;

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
                for (SesionAbierta a : abiertas) {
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
            if (latido) latidoEscrito = ahora;
            pulsoEscrito = ahora;
            for (SesionCerrada s : cerradas)
                Diag.log(c, "SESION", s.paquete + " inicio=" + s.intervalo.inicio + " fin=" + s.intervalo.fin
                        + " dur=" + seg(s.intervalo.duracion()) + " cierre=" + s.cierre);
            if (otroArranque) Diag.log(c, "CICLO", "otro arranque: pulso anterior " + pulso + ", ahora " + reloj);
            avisos = trans;
        }
        for (Transicion t : avisos) {
            Diag.log(c, "CICLO", t.toString() + " retraso=" + seg(Math.max(0, System.currentTimeMillis() - t.wall)));
            notificar(t);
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

    // ---------- avisos (fase 3: el bloqueo es simulado) ----------

    private void notificar(Transicion t) {
        String titulo;
        switch (t.tipo) {
            case AVISO: titulo = "Quedan 2 minutos de " + nombre(c, t.paquete); break;
            case BLOQUEO: titulo = nombre(c, t.paquete) + " se habria bloqueado"; break;
            case DESBLOQUEO: titulo = nombre(c, t.paquete) + " vuelve a estar disponible"; break;
            default: return;
        }
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CANAL, "Limites de uso", NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent pi = PendingIntent.getActivity(c, 0, new Intent(c, LimitesActivity.class), PendingIntent.FLAG_IMMUTABLE);
            Notification n = new Notification.Builder(c, CANAL).setSmallIcon(R.drawable.ic_game)
                    .setContentTitle(titulo)
                    .setContentText("Bloqueo simulado (fase 3) - ciclo " + t.ciclo)
                    .setContentIntent(pi).setAutoCancel(true).build();
            nm.notify(1000 + (t.paquete.hashCode() & 0xFFFF), n);
        } catch (Exception ex) {
            Diag.error(c, "LIMITES", "no se pudo notificar " + t, ex);
        }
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
                + " ancla_wall, ancla_elapsed, ancla_boot, espera_base_ms, limite_ms, espera_ms, reglas FROM ciclo", null)) {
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
