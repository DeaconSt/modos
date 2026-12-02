package com.gordillo.modos;

import android.app.ActivityManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.view.WindowManager;

import java.util.HashSet;
import java.util.Set;

/** Logica comun de los modos. La usan la app, el boton del panel y el servicio. */
public class Modes {
    public static final String JUEGO = "juego", AHORRO = "ahorro", NOCHE = "noche";
    static final String TAG = "Modos";
    /** true mientras el modo juego lo puso el automatico (para volver al modo anterior al salir del juego). */
    static final String AUTO_ACTIVO = "auto_activo";

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("modos", Context.MODE_PRIVATE);
    }

    public static String actual(Context c) { return prefs(c).getString("modo", AHORRO); }

    public static Set<String> juegos(Context c) {
        return new HashSet<>(prefs(c).getStringSet("juegos", new HashSet<>()));
    }

    /**
     * Aplica un modo. Devuelve un texto para mostrar.
     * Sincronizado: la llaman la pantalla, el boton del panel y el servicio desde hilos distintos,
     * y el orden importa (la rotacion lee el modo anterior). Puede tardar por liberarRam: no llamar
     * desde el hilo principal.
     */
    public static synchronized String aplicar(Context c, String modo) {
        SharedPreferences p = prefs(c);
        ContentResolver cr = c.getContentResolver();
        StringBuilder err = new StringBuilder();
        String extra = "";

        try {
            String anim = JUEGO.equals(modo) ? "0" : "0.5";
            Settings.Global.putString(cr, "window_animation_scale", anim);
            Settings.Global.putString(cr, "transition_animation_scale", anim);
            Settings.Global.putString(cr, "animator_duration_scale", anim);
            if (!JUEGO.equals(modo)) {
                Settings.Global.putInt(cr, "wifi_scan_always_enabled", 0);
                Settings.Global.putInt(cr, "ble_scan_always_enabled", 0);
            }
        } catch (SecurityException e) { err.append("Falta permiso WRITE_SECURE_SETTINGS. "); }

        try {
            // Rotacion: al entrar en juego la bloquea en la orientacion actual; al salir la restaura
            if (JUEGO.equals(modo) && p.getBoolean("bloquear_rotacion", true)) {
                if (!JUEGO.equals(actual(c))) {
                    p.edit().putInt("rot_prev", Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0)).apply();
                }
                int rot = ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation();
                Settings.System.putInt(cr, Settings.System.USER_ROTATION, rot);
                Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0);
            } else if (JUEGO.equals(actual(c)) && !JUEGO.equals(modo) && p.contains("rot_prev")) {
                Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, p.getInt("rot_prev", 0));
            }

            switch (modo) {
                case JUEGO:
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, p.getInt("brillo_juego", 200));
                    Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, p.getInt("apagado_juego", 600000));
                    Settings.System.putInt(cr, "eyes_protection_mode", 0);
                    break;
                case NOCHE:
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, p.getInt("brillo_noche", 8));
                    Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, 60000);
                    Settings.System.putInt(cr, "eyes_protection_mode", 1);
                    break;
                default:
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 1);
                    Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, p.getInt("apagado_ahorro", 120000));
                    Settings.System.putInt(cr, "eyes_protection_mode", 0);
            }
        } catch (SecurityException e) { err.append("Falta permiso WRITE_SETTINGS. "); }

        // No molestar: en juego y noche
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.isNotificationPolicyAccessGranted()) {
            boolean dnd = (JUEGO.equals(modo) && p.getBoolean("dnd_juego", true)) || NOCHE.equals(modo);
            nm.setInterruptionFilter(dnd ? NotificationManager.INTERRUPTION_FILTER_PRIORITY
                                         : NotificationManager.INTERRUPTION_FILTER_ALL);
        }

        if (JUEGO.equals(modo)) extra = "\n" + liberarRam(c);

        SharedPreferences.Editor ed = p.edit().putString("modo", modo);
        // Salir de juego (a mano o por el automatico) anula la vuelta automatica pendiente
        if (!JUEGO.equals(modo)) ed.remove(AUTO_ACTIVO);
        ed.apply();
        TileService.requestListeningState(c, new ComponentName(c, ModeTile.class));
        Intent i = new Intent(c, MonitorService.class).setAction(MonitorService.ACTION_REFRESH);
        try { c.startForegroundService(i); } catch (Exception e) { Diag.error(c, "MODO", "no se pudo avisar al servicio", e); }

        Diag.log(c, "MODO", modo + (err.length() > 0 ? " " + err : "") + (extra.isEmpty() ? "" : " " + extra.trim()));
        if (err.length() > 0) return err.toString();
        String n = JUEGO.equals(modo) ? "Modo juego" : NOCHE.equals(modo) ? "Modo noche" : "Modo ahorro";
        return n + " activado" + extra;
    }

    public static String liberarRam(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long antes = mi.availMem;
        for (ApplicationInfo a : c.getPackageManager().getInstalledApplications(0)) {
            if (!a.packageName.equals(c.getPackageName())) am.killBackgroundProcesses(a.packageName);
        }
        am.getMemoryInfo(mi);
        return "RAM libre: " + (mi.availMem >> 20) + " MB (+" + Math.max(0, (mi.availMem - antes) >> 20) + " MB)";
    }

    /** Cierra los procesos de fondo de GBox y sus apps. Devuelve cuantos paquetes toco. */
    public static int cerrarGbox(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        int n = 0;
        for (ApplicationInfo a : c.getPackageManager().getInstalledApplications(0)) {
            if (a.packageName.startsWith("com.gbox.")) { am.killBackgroundProcesses(a.packageName); n++; }
        }
        return n;
    }

    public static boolean esGbox(String pkg) { return pkg != null && pkg.startsWith("com.gbox."); }

    public static long ramLibreMb(Context c) {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
        return mi.availMem >> 20;
    }
}
