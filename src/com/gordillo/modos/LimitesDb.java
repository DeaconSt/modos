package com.gordillo.modos;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * Base de datos de los limites de uso (limites.db), separada de las preferencias de los modos.
 * Una version anterior de la app simplemente la ignora, lo que permite volver atras sin perder los modos.
 *
 * Version 1 (fase 1B): solo la tabla meta (clave/valor), para fijar la version de esquema.
 * Las tablas del contador y de los ciclos llegan en las fases 2 y 3 con onUpgrade.
 */
public class LimitesDb extends SQLiteOpenHelper {
    static final String NOMBRE = "limites.db";
    static final int VERSION = 1;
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
    }

    @Override public void onUpgrade(SQLiteDatabase db, int antes, int ahora) {
        // Migraciones futuras: un bloque por version, siempre dentro de la transaccion que abre SQLiteOpenHelper.
    }

    @Override public void onDowngrade(SQLiteDatabase db, int antes, int ahora) {
        // Nunca borrar datos al volver atras: la version anterior trabaja solo con lo que conoce.
        throw new IllegalStateException("limites.db version " + antes + " es mas nueva que la app (" + ahora + ")");
    }

    /** Version de esquema en disco, o un texto de error. Abre (y crea si falta) la base. */
    public static String version(Context c) {
        try { return String.valueOf(get(c).getReadableDatabase().getVersion()); }
        catch (Exception e) { return "error: " + e.getMessage(); }
    }
}
