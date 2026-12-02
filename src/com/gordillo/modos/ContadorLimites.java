package com.gordillo.modos;

import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.provider.Settings;

import com.gordillo.modos.engine.EventoUso;
import com.gordillo.modos.engine.Lote;
import com.gordillo.modos.engine.ReconstructorSesiones;
import com.gordillo.modos.engine.ReconstructorSesiones.SesionAbierta;
import com.gordillo.modos.engine.ReconstructorSesiones.SesionCerrada;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Contador de uso en modo observacion (fase 2): mide el tiempo en primer plano de las apps observadas, sin ciclos
 * ni bloqueo. Corre en su propio hilo "limites" dentro de MonitorService y solo con Funciones.LIMITES activa.
 *
 * Cada 5 s: queryEvents(cursor, ahora) -> motor (ReconstructorSesiones) -> UNA transaccion con los intervalos
 * cerrados, las sesiones abiertas y el cursor. Latido cada 15 s mientras haya una observada en primer plano:
 * tras un reinicio (EMUI no deja PAUSED) la sesion se cierra en el ultimo latido.
 * Es el unico escritor de su estado; Rescate (OBSERVAR) solo cambia la lista de observadas, con el mismo cerrojo.
 * Nada de aqui toca las preferencias de los modos, y cualquier fallo se captura y se registra en Diag.
 */
final class ContadorLimites {
    static final long PERIODO_MS = 5000, LATIDO_MS = 15000;
    /** Sin cursor (primera vez): se mira la ultima hora para encontrar una sesion ya abierta. */
    static final long VENTANA_INICIAL_MS = 3600000;
    private static final Object CERROJO = new Object();

    private final Context c;
    private HandlerThread hilo;
    private volatile Handler h;
    private volatile boolean activo;
    private long latidoEscrito;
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
        synchronized (CERROJO) {
            SQLiteDatabase db = LimitesDb.get(c).getWritableDatabase();
            Map<String, Long> obs = observadas(db);
            if (obs.isEmpty()) return;
            long ahora = System.currentTimeMillis();
            com.gordillo.modos.engine.Cursor cursor = com.gordillo.modos.engine.Cursor.desde(
                    metaLong(db, "cursor_ts", ahora - VENTANA_INICIAL_MS), meta(db, "cursor_borde", ""));
            ReconstructorSesiones r = new ReconstructorSesiones(obs, metaLong(db, "latido_wall", ReconstructorSesiones.SIN_PAUSA),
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
            r.cerrarAnterioresA(ahora - SystemClock.elapsedRealtime());

            List<SesionCerrada> cerradas = r.tomarCerradas();
            boolean latido = r.hayObservadaEnPrimerPlano() && ahora - latidoEscrito >= LATIDO_MS;
            if (nuevos == 0 && cerradas.isEmpty() && !latido) return;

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
                for (SesionAbierta a : r.abiertas()) {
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
                    ponerMeta(db, "latido_elapsed", String.valueOf(SystemClock.elapsedRealtime()));
                    ponerMeta(db, "latido_boot", String.valueOf(boot()));
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            if (latido) latidoEscrito = ahora;
            for (SesionCerrada s : cerradas)
                Diag.log(c, "SESION", s.paquete + " inicio=" + s.intervalo.inicio + " fin=" + s.intervalo.fin
                        + " dur=" + seg(s.intervalo.duracion()) + " cierre=" + s.cierre);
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

    // ---------- control por ADB (Rescate) ----------

    /** Sustituye la lista de observadas. Las nuevas cuentan desde ahora (D5); las quitadas conservan sus intervalos. */
    static String observar(Context c, Collection<String> paquetes) {
        synchronized (CERROJO) {
            SQLiteDatabase db = LimitesDb.get(c).getWritableDatabase();
            long ahora = System.currentTimeMillis();
            Set<String> antes = observadas(db).keySet(), nuevas = new LinkedHashSet<>(paquetes);
            List<String> altas = new ArrayList<>(), bajas = new ArrayList<>();
            db.beginTransaction();
            try {
                for (String p : antes) if (!nuevas.contains(p)) { db.delete("observada", "paquete=?", new String[]{p}); bajas.add(p); }
                for (String p : nuevas) if (!antes.contains(p)) {
                    ContentValues v = new ContentValues();
                    v.put("paquete", p);
                    v.put("desde_wall", ahora);
                    db.insert("observada", null, v);
                    altas.add(p);
                }
                if (meta(db, "cursor_ts", null) == null) ponerMeta(db, "cursor_ts", String.valueOf(ahora - VENTANA_INICIAL_MS));
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            return "observadas=" + nuevas + " altas=" + altas + " bajas=" + bajas;
        }
    }

    /** Totales por paquete observado (hoy y desde el alta) y sesiones abiertas, una linea por dato. */
    static List<String> estado(Context c) {
        List<String> r = new ArrayList<>();
        SQLiteDatabase db = LimitesDb.get(c).getReadableDatabase();
        long ahora = System.currentTimeMillis();
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
        long medianoche = cal.getTimeInMillis();
        Map<String, Long> obs = observadas(db);
        Map<String, SesionAbierta> abiertas = new LinkedHashMap<>();
        for (SesionAbierta a : abiertas(db)) abiertas.put(a.paquete, a);
        for (Map.Entry<String, Long> o : obs.entrySet()) {
            String p = o.getKey();
            long total = 0, hoy = 0, n = 0;
            try (Cursor k = db.rawQuery("SELECT inicio_wall, fin_wall FROM intervalo WHERE paquete=?", new String[]{p})) {
                while (k.moveToNext()) {
                    long a = k.getLong(0), b = k.getLong(1);
                    total += b - a;
                    hoy += Math.max(0, b - Math.max(a, medianoche));
                    n++;
                }
            }
            String abierta = "no";
            SesionAbierta a = abiertas.get(p);
            if (a != null) {
                long ini = Math.max(a.inicio, o.getValue()), fin = Math.max(ini, a.finProvisional(ahora));
                abierta = "desde " + a.inicio + " lleva " + seg(fin - ini) + (a.pausa != ReconstructorSesiones.SIN_PAUSA ? " (pausada)" : "");
                hoy += Math.max(0, fin - Math.max(ini, medianoche));
                total += fin - ini;
            }
            r.add(p + " desde=" + o.getValue() + " hoy=" + seg(hoy) + " total=" + seg(total) + " sesiones=" + n + " abierta=" + abierta);
        }
        if (obs.isEmpty()) r.add("sin apps observadas");
        r.add("cursor_ts=" + meta(db, "cursor_ts", "-") + " latido_wall=" + meta(db, "latido_wall", "-")
                + " latido_boot=" + meta(db, "latido_boot", "-") + " abiertas=" + abiertas.keySet());
        return r;
    }

    // ---------- acceso a la base ----------

    private static Map<String, Long> observadas(SQLiteDatabase db) {
        Map<String, Long> m = new LinkedHashMap<>();
        try (Cursor k = db.rawQuery("SELECT paquete, desde_wall FROM observada ORDER BY paquete", null)) {
            while (k.moveToNext()) m.put(k.getString(0), k.getLong(1));
        }
        return m;
    }

    private static List<SesionAbierta> abiertas(SQLiteDatabase db) {
        List<SesionAbierta> l = new ArrayList<>();
        try (Cursor k = db.rawQuery("SELECT paquete, inicio_wall, actividades, pausa_wall FROM sesion_abierta", null)) {
            while (k.moveToNext())
                l.add(new SesionAbierta(k.getString(0), k.getLong(1), SesionAbierta.actividadesDe(k.getString(2)),
                        k.isNull(3) ? ReconstructorSesiones.SIN_PAUSA : k.getLong(3)));
        }
        return l;
    }

    private static String meta(SQLiteDatabase db, String clave, String porDefecto) {
        try (Cursor k = db.rawQuery("SELECT valor FROM meta WHERE clave=?", new String[]{clave})) {
            return k.moveToFirst() ? k.getString(0) : porDefecto;
        }
    }

    private static long metaLong(SQLiteDatabase db, String clave, long porDefecto) {
        String v = meta(db, clave, null);
        try { return v == null ? porDefecto : Long.parseLong(v); } catch (NumberFormatException e) { return porDefecto; }
    }

    private static void ponerMeta(SQLiteDatabase db, String clave, String valor) {
        ContentValues v = new ContentValues();
        v.put("clave", clave);
        v.put("valor", valor);
        db.insertWithOnConflict("meta", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private int boot() { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1); }

    static String seg(long ms) { return String.format(Locale.US, "%.1fs", ms / 1000.0); }
}
