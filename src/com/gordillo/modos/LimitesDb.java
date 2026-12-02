package com.gordillo.modos;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * Base de datos de los limites de uso (limites.db), separada de las preferencias de los modos.
 * Una version anterior de la app simplemente la ignora, lo que permite volver atras sin perder los modos.
 *
 * Version 1 (fase 1B): tabla meta (clave/valor).
 * Version 2 (fase 2, contador en modo observacion):
 *   observada(paquete, desde_wall)                               apps observadas y su fecha de alta
 *   sesion_abierta(paquete, inicio_wall, actividades, pausa_wall) estado del reconstructor entre consultas
 *   intervalo(id, paquete, inicio_wall, fin_wall, cierre)         sesiones cerradas; solo se anaden (auditable)
 *   meta: cursor_ts, cursor_borde, latido_wall, latido_elapsed, latido_boot
 */
public class LimitesDb extends SQLiteOpenHelper {
    static final String NOMBRE = "limites.db";
    static final int VERSION = 2;
    private static LimitesDb instancia;

    private LimitesDb(Context c) { super(c.getApplicationContext(), NOMBRE, null, VERSION); }

    public static synchronized LimitesDb get(Context c) {
        if (instancia == null) instancia = new LimitesDb(c);
        return instancia;
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.enableWriteAheadLogging();   // escrituras atomicas y lecturas concurrentes
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE meta (clave TEXT PRIMARY KEY, valor TEXT NOT NULL)");
        db.execSQL("INSERT INTO meta (clave, valor) VALUES ('creada_wall', '" + System.currentTimeMillis() + "')");
        onUpgrade(db, 1, VERSION);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int antes, int ahora) {
        // Un bloque por version, dentro de la transaccion que abre SQLiteOpenHelper.
        if (antes < 2) {
            db.execSQL("CREATE TABLE observada (paquete TEXT PRIMARY KEY, desde_wall INTEGER NOT NULL)");
            db.execSQL("CREATE TABLE sesion_abierta (paquete TEXT PRIMARY KEY, inicio_wall INTEGER NOT NULL,"
                    + " actividades TEXT NOT NULL, pausa_wall INTEGER)");
            // UNIQUE(paquete, inicio_wall): defensa extra contra duplicados (se inserta con OR IGNORE)
            db.execSQL("CREATE TABLE intervalo (id INTEGER PRIMARY KEY AUTOINCREMENT, paquete TEXT NOT NULL,"
                    + " inicio_wall INTEGER NOT NULL, fin_wall INTEGER NOT NULL, cierre TEXT NOT NULL,"
                    + " UNIQUE (paquete, inicio_wall))");
            db.execSQL("CREATE INDEX intervalo_fin ON intervalo (paquete, fin_wall)");
        }
    }

    @Override public void onDowngrade(SQLiteDatabase db, int antes, int ahora) {
        // Nunca borrar datos al volver atras: la version anterior trabaja solo con lo que conoce.
        throw new IllegalStateException("limites.db version " + antes + " es mas nueva que la app (" + ahora + ")");
    }

    /** Version de esquema en disco, o un texto de error. Abre (y crea o migra si hace falta) la base. */
    public static String version(Context c) {
        try { return String.valueOf(get(c).getReadableDatabase().getVersion()); }
        catch (Exception e) { return "error: " + e.getMessage(); }
    }
}
