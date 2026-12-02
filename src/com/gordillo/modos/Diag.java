package com.gordillo.modos;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Registro de diagnostico, legible desde el PC sin root:
 *   adb pull /sdcard/Android/data/com.gordillo.modos/files/diag
 * Un archivo por dia (modos-AAAAMMDD.tsv), se conservan 14 dias.
 * Columnas: hora_local, wall_ms, elapsed_ms, boot_count, fuente, mensaje...
 * Nunca lanza excepciones: un fallo del registro no debe afectar a la app.
 */
public final class Diag {
    private static final SimpleDateFormat HORA = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
    private static final SimpleDateFormat DIA = new SimpleDateFormat("yyyyMMdd", Locale.US);
    private static final int DIAS = 14;
    private static String ultimoDiaLimpio = "";

    private Diag() {}

    public static synchronized void log(Context c, String fuente, String msg) {
        Log.i(Modes.TAG, fuente + " " + msg);
        try {
            long w = System.currentTimeMillis();
            int boot = Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
            File dir = c.getExternalFilesDir("diag");
            if (dir == null) return;   // almacenamiento no disponible (antes del primer desbloqueo)
            String dia = DIA.format(new Date(w));
            try (FileWriter fw = new FileWriter(new File(dir, "modos-" + dia + ".tsv"), true)) {
                fw.write(HORA.format(new Date(w)) + "\t" + w + "\t" + SystemClock.elapsedRealtime() + "\t" + boot
                        + "\t" + fuente + "\t" + msg + "\n");
            }
            if (!dia.equals(ultimoDiaLimpio)) { ultimoDiaLimpio = dia; limpiar(dir, w); }
        } catch (Exception e) {
            Log.w(Modes.TAG, "no se pudo escribir el diagnostico", e);
        }
    }

    public static void error(Context c, String fuente, String msg, Throwable t) {
        Log.w(Modes.TAG, fuente + " " + msg, t);
        log(c, fuente, "ERROR " + msg + ": " + t);
    }

    private static void limpiar(File dir, long ahora) {
        String limite = DIA.format(new Date(ahora - DIAS * 86400000L));
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String n = f.getName();
            if (n.startsWith("modos-") && n.endsWith(".tsv") && n.substring(6, 14).compareTo(limite) < 0) f.delete();
        }
    }
}
