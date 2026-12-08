package com.gordillo.modos.sonda;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Registro de diagnostico en /sdcard/Android/data/com.gordillo.modos.sonda/files/diag/sonda-AAAAMMDD.tsv
 * Columnas: hora_local, wall_ms, elapsed_ms, uptime_ms, boot_count, fuente, mensaje...
 */
final class Registro {
    private static final SimpleDateFormat HORA = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
    private static final SimpleDateFormat DIA = new SimpleDateFormat("yyyyMMdd", Locale.US);

    private Registro() {}

    static synchronized void log(Context c, String fuente, String msg) {
        long w = System.currentTimeMillis();
        long e = SystemClock.elapsedRealtime();
        long u = SystemClock.uptimeMillis();
        int boot = Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        String linea = HORA.format(new Date(w)) + "\t" + w + "\t" + e + "\t" + u + "\t" + boot + "\t" + fuente + "\t" + msg;
        android.util.Log.i("Sonda", fuente + " " + msg);
        File dir = c.getExternalFilesDir("diag");
        if (dir == null) { android.util.Log.w("Sonda", "almacenamiento externo no disponible"); return; }
        try (FileWriter fw = new FileWriter(new File(dir, "sonda-" + DIA.format(new Date(w)) + ".tsv"), true)) {
            fw.write(linea);
            fw.write('\n');
        } catch (IOException ex) {
            android.util.Log.w("Sonda", "no se pudo escribir el registro", ex);
        }
    }

    static synchronized String hora(long ms) { return HORA.format(new Date(ms)); }
}
